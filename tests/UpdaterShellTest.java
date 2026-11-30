package com.android.cts.kitsunebihome;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.lang.reflect.*;
import java.util.concurrent.*;
import android.content.Context;

/** No device, shell, install or reboot. Exercises only production pure engine with fake boundaries. */
public final class UpdaterShellTest {
    static int checks;
    static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
    static final String HELP="install-create [-r] [-S BYTES]\ninstall-write [-S BYTES] SESSION_ID SPLIT_NAME [PATH|-]\n If the path is '-', data will be read from stdin.\ninstall-commit SESSION_ID\n";
    static final class Source implements UpdaterShell.Source {
        byte[] bytes={1,2,3,4};long length=4;String pkg="example.test",hash;int opened,rechecks;boolean changed,closed;
        Source()throws Exception{hash=UpdaterCandidateHash(bytes);}
        public String packageName(){return pkg;}public long version(){return 12;}public long size(){return length;}
        public String sha256(){return hash;}
        public void recheck()throws Exception{rechecks++;if(changed&&rechecks==2)throw new IOException("Play-installed or replaced");}
        public InputStream open(){opened++;return new ByteArrayInputStream(bytes){public void close(){closed=true;}};}
    }
    static String UpdaterCandidateHash(byte[] b)throws Exception{
        StringBuilder s=new StringBuilder();for(byte d:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format("%02x",d&255));return s.toString();
    }
    static final class Journal implements UpdaterShell.Journal {
        boolean busy,recorded,finish,deny,persistFail,reserveFail;List<String> events;
        Journal(List<String> e){events=e;}
        public String reserve(UpdaterShell.Source s,String backend)throws Exception{
            events.add("reserve");if(deny)return null;busy=true;if(reserveFail)throw new IOException("fsync failed");return "token";
        }
        public boolean session(String token,int id){events.add("session");recorded=!persistFail;return recorded;}
        public boolean success(String token){events.add("success");finish=true;busy=false;return true;}
    }
    static final class Backend implements UpdaterShell.Backend {
        List<String> events;Journal journal;String failAt="",create="Success: created install session [42]",help=HELP;
        String written="Success: streamed 4 bytes",commit="Success";boolean allowed=true,closed,partial,dropAfterCreate,complete=true;
        Backend(List<String> e){events=e;}
        public String name(){return "adb";}public boolean allowed(){return allowed;}
        public UpdaterShell.Reply execute(UpdaterShell.Operation op,InputStream input)throws Exception {
            String k=op.kind.name();events.add(k);
            if(k.equals("CREATE"))check(journal.busy,"reservation must precede create");
            if(k.equals("WRITE"))check(journal.recorded,"durable session must precede write");
            if(failAt.equals(k))throw new IOException("Lost output / timeout");
            switch(op.kind){
                case HELP:return new UpdaterShell.Reply(help,true);
                case CREATE:if(dropAfterCreate)allowed=false;return new UpdaterShell.Reply(create,complete);
                case WRITE:
                    check(Arrays.equals(op.args(),new String[]{"install-write","-S","4","42","base.apk","-"})||op.size!=4,"typed stdin write");
                    if(partial)input.read();else {byte[] b=new byte[3];while(input.read(b)!=-1){}}
                    return new UpdaterShell.Reply(written,true);
                case COMMIT:return new UpdaterShell.Reply(commit,true);
                default:throw new AssertionError();
            }
        }
        public void close(){closed=true;}
    }
    static final class Fixture {
        List<String> events=new ArrayList<>();Source source;Journal journal=new Journal(events);Backend backend=new Backend(events);
        Fixture()throws Exception{source=new Source();backend.journal=journal;}
        UpdaterShell.Status run(){return UpdaterShell.install(source,backend,journal);}
        void unknown(){check(run()==UpdaterShell.Status.UNKNOWN,"must remain unknown");check(journal.busy&&!journal.finish,"unknown keeps reboot barrier busy");check(!events.contains("success"),"no false release");}
    }
    static Object acquireGuard(Context c)throws Exception {return acquireGuard(c,"JournalGuard");}
    static Object acquireGuard(Context c,String name)throws Exception {
        Class<?> type=Class.forName("com.android.cts.kitsunebihome.UpdaterShellTransport$"+name);
        Method acquire=type.getDeclaredMethod("acquire",Context.class);acquire.setAccessible(true);
        return acquire.invoke(null,c);
    }
    static int probe(File lock)throws Exception {
        String code="import fcntl,sys\nf=open(sys.argv[1],'a+b')\ntry: fcntl.lockf(f,fcntl.LOCK_EX|fcntl.LOCK_NB)\nexcept BlockingIOError: sys.exit(17)\n";
        Process p=new ProcessBuilder("python3","-c",code,lock.getAbsolutePath()).inheritIO().start();
        if(!p.waitFor(10,TimeUnit.SECONDS)){p.destroyForcibly();throw new AssertionError("Lock probe hung");}
        return p.exitValue();
    }
    static void locking(Context c)throws Exception {
        locking(c,"JournalGuard","updater-shell-session.lock");
        locking(c,"EngineGuard","updater-shell-engine.lock");
    }
    static void locking(Context c,String guard,String filename)throws Exception {
        Object held=acquireGuard(c,guard);check(held!=null,"journal guard acquired");
        File path=new File(c.getNoBackupFilesDir(),filename);
        try {
            check(acquireGuard(c,guard)==null,"same-thread recursion rejected before fd open");
            for(int i=0;i<8;i++) {
                FutureTask<Object> other=new FutureTask<>(()->acquireGuard(c,guard));
                Thread t=new Thread(other,"journal-contention");t.setDaemon(true);t.start();
                check(other.get(5,TimeUnit.SECONDS)==null,"second thread fails closed without waiting");
                check(probe(path)==17,"external process still blocked after losing thread returns");
            }
        }finally{((Closeable)held).close();}
        check(probe(path)==0,"external process can lock after fd close");
        check(acquireGuard(new Context(new File(c.getNoBackupFilesDir(),"missing/dir")),guard)==null,"open failure fails closed");
        Object again=acquireGuard(c,guard);check(again!=null,"gate released after fd-open failure");((Closeable)again).close();
    }
    static Properties journal(File file)throws Exception {
        Properties p=new Properties();try(InputStream in=new FileInputStream(file)){p.load(in);}return p;
    }
    static void writeJournal(File file,Properties p)throws Exception {
        try(FileOutputStream out=new FileOutputStream(file)){p.store(out,null);out.getFD().sync();}
    }
    static void reconciliation(Context c)throws Exception {
        UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(c);
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.IDLE,"idle recovery");
        String countdown=barrier.reserveCountdown();
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.OTHER_OWNER,"countdown untouched");
        check(barrier.cancelCountdown(countdown),"cleanup fake countdown");
        String app=barrier.reserveInstall("app","example.test",12);
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.OTHER_OWNER,"normal installer untouched");
        check(barrier.finishInstall(app),"cleanup fake app reservation");
        Source source=new Source();UpdaterCandidate candidate=new UpdaterCandidate();candidate.sha256=source.hash;
        UpdaterShellTransport.Journal writer=new UpdaterShellTransport.Journal(c,candidate);
        String token=writer.reserve(source,"adb");check(token!=null,"durable shell reserve");
        check(writer.session(token,42),"durable shell session");
        File file=new File(c.getNoBackupFilesDir(),"updater-shell-session.state");Properties good=journal(file);
        UpdaterCandidate.next=new UpdaterCandidate.Installed(12,null,new byte[][]{{1}});
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"external matching install without terminal proof stays busy");
        // Model crash after positively confirmed commit journal fsync, before barrier clear.
        good.setProperty("terminal","success");writeJournal(file,good);
        for(String key:new String[]{"token","backend","package","version","session","schema","sha256","size","currentSignerSha256"}) {
            Properties bad=new Properties();bad.putAll(good);
            String value=key.equals("token")?"00000000-0000-0000-0000-000000000000":key.equals("backend")?"root":key.equals("package")?"other.test":key.equals("version")?"13":key.equals("session")?"43":"bad";
            bad.setProperty(key,value);writeJournal(file,bad);
            check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"mismatched or malformed "+key);
            check(barrier.read().busy(),"mismatch leaves barrier busy");
        }
        writeJournal(file,good);
        try(FileOutputStream out=new FileOutputStream(file,true)){out.write(("\ntoken="+token+"\n").getBytes("UTF-8"));}
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"duplicate properties rejected");
        Properties extra=new Properties();extra.putAll(good);extra.setProperty("surprise","value");writeJournal(file,extra);
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"unknown schema keys rejected");
        writeJournal(file,good);
        for(long version:new long[]{11,13}) {
            UpdaterCandidate.next=new UpdaterCandidate.Installed(version,null,new byte[][]{{1}});
            check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"installed version must equal target");
        }
        for(byte[][] certs:new byte[][][]{{{2}},{{1},{2}},new byte[0][]}) {
            UpdaterCandidate.next=new UpdaterCandidate.Installed(12,null,certs);
            check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"exact full current signer set required");
        }
        UpdaterCandidate.next=new UpdaterCandidate.Installed(12,"com.android.vending",new byte[][]{{1}});
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"Play blocks recovery release");
        UpdaterCandidate.next=null;
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"null installed result is not proof");
        UpdaterCandidate.unavailable=true;
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"PM failure is not proof");UpdaterCandidate.unavailable=false;
        Object held=acquireGuard(c);
        try{check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"reentrant reconcile fails closed");}
        finally{((Closeable)held).close();}
        check(barrier.read().busy(),"all unknown recovery cases remain busy");
        UpdaterCandidate.next=new UpdaterCandidate.Installed(12,null,new byte[][]{{1}});
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.CONFIRMED_INSTALLED,"exact installed proof releases");
        check(!barrier.read().busy()&&file.exists(),"journal retained after release");
        token=writer.reserve(source,"root");check(token!=null,"new root reservation");
        writeJournal(file,good);
        check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"stale old journal cannot release new token");
        check(barrier.read().busy(),"new owner remains busy");
    }
    static final class BlockedBackend implements UpdaterShell.Backend {
        final UpdaterShell.Kind point;final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        boolean detach;volatile Thread worker;
        BlockedBackend(UpdaterShell.Kind p,boolean timeout){point=p;detach=timeout;}
        public String name(){return "adb";}public boolean allowed(){return true;}public void close(){}
        public UpdaterShell.Reply execute(UpdaterShell.Operation op,InputStream bytes)throws Exception {
            if(op.kind==point) {
                if(detach){
                    worker=new Thread(()->{entered.countDown();try{release.await();}catch(InterruptedException ignored){}},"fake-late-transport");
                    worker.setDaemon(true);worker.start();
                    if(!entered.await(5,TimeUnit.SECONDS))throw new AssertionError("Detached worker failed to start");
                    throw new IOException("Timeout while backend is still active");
                }
                entered.countDown();if(!release.await(10,TimeUnit.SECONDS))throw new AssertionError("Test failed to release backend");
                return null; // Lost output must never become terminal success.
            }
            switch(op.kind){
                case HELP:return new UpdaterShell.Reply(HELP,true);
                case CREATE:return new UpdaterShell.Reply("Success: created install session [42]",true);
                case WRITE:byte[] b=new byte[8];while(bytes.read(b)!=-1){}return new UpdaterShell.Reply("Success",true);
                case COMMIT:return new UpdaterShell.Reply("Success",true);
                default:throw new AssertionError();
            }
        }
    }
    static void activeEngine(Context parent)throws Exception {
        File confirmed=new File(parent.getNoBackupFilesDir(),"confirmed");check(confirmed.mkdir(),"create confirmed fixture");
        Context done=new Context(confirmed);Source approved=new Source();UpdaterCandidate signer=new UpdaterCandidate();signer.sha256=approved.hash;
        check(UpdaterShellTransport.install(done,approved,new BlockedBackend(null,false),new UpdaterShellTransport.Journal(done,signer))==UpdaterShell.Status.SUCCESS,"positive completed commit succeeds");
        check("success".equals(journal(new File(confirmed,"updater-shell-session.state")).getProperty("terminal")),"positive success persisted before release");
        check(!UpdateRebootBarrier.forContext(done).read().busy(),"positive completed commit releases barrier");
        for(UpdaterShell.Kind point:new UpdaterShell.Kind[]{UpdaterShell.Kind.WRITE,UpdaterShell.Kind.COMMIT}) {
            for(boolean detached:new boolean[]{false,true}) {
                File dir=new File(parent.getNoBackupFilesDir(),point.name()+detached);check(dir.mkdir(),"create isolated engine fixture");
                Context c=new Context(dir);Source source=new Source();UpdaterCandidate candidate=new UpdaterCandidate();candidate.sha256=source.hash;
                UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(c);
                UpdaterShellTransport.Journal journal=new UpdaterShellTransport.Journal(c,candidate);
                BlockedBackend backend=new BlockedBackend(point,detached);
                FutureTask<UpdaterShell.Status> result=new FutureTask<>(()->UpdaterShellTransport.install(c,source,backend,journal));
                Thread engine=new Thread(result,"fake-shell-engine");engine.setDaemon(true);engine.start();
                try {
                    check(backend.entered.await(5,TimeUnit.SECONDS),"engine reached blocked "+point);
                    UpdaterCandidate.next=new UpdaterCandidate.Installed(12,null,new byte[][]{{1}});
                    if(detached) {
                        check(result.get(5,TimeUnit.SECONDS)==UpdaterShell.Status.UNKNOWN,"engine timed out while fake transport remains active");
                        check(backend.worker.isAlive(),"fake timed-out transport is still active");
                    }else {
                        check(probe(new File(dir,"updater-shell-engine.lock"))==17,"active engine gate held cross-process");
                        Fixture competing=new Fixture();
                        check(UpdaterShellTransport.install(c,competing.source,competing.backend,competing.journal)==UpdaterShell.Status.BUSY,"competing engine cannot enter");
                        check(competing.events.isEmpty(),"competing engine cannot dispatch help or session operations");
                    }
                    check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"matching external install cannot clear blocked or timed-out "+point);
                    check(barrier.read().busy()&&barrier.reserveCountdown()==null,"reboot remains barred while backend may still act");
                }finally{backend.release.countDown();}
                check(result.get(5,TimeUnit.SECONDS)==UpdaterShell.Status.UNKNOWN,"lost output remains unknown");
                if(backend.worker!=null)backend.worker.join(5000);
                check(UpdaterShellTransport.reconcile(c)==UpdaterShellTransport.ReconcileStatus.UNKNOWN,"quiescence alone without positive terminal result is not completion");
                check(barrier.read().busy(),"unknown result remains busy after engine exits");
            }
        }
    }
    public static void main(String[] args)throws Exception {
        Fixture f=new Fixture();check(f.run()==UpdaterShell.Status.SUCCESS,"success");
        check(f.events.equals(Arrays.asList("HELP","reserve","CREATE","session","WRITE","COMMIT","success")),"strict durable ordering");
        check(f.source.opened==1&&f.source.closed&&f.source.rechecks==2&&f.backend.closed,"one stream, recheck and close");
        check(!f.journal.busy,"confirmed success releases");
        for(String point:new String[]{"CREATE","WRITE","COMMIT"}){f=new Fixture();f.backend.failAt=point;f.unknown();}
        for(String output:new String[]{"","Success","Success: created install session [2147483648]","Success: created install session [42]\nFailure","Success: created install session [-2]"}){
            f=new Fixture();f.backend.create=output;f.unknown();check(!f.events.contains("WRITE"),"lost/malformed create must not write");
        }
        f=new Fixture();f.backend.complete=false;f.unknown();
        f=new Fixture();f.journal.persistFail=true;f.unknown();check(!f.events.contains("WRITE"),"persist failure prevents bytes");
        f=new Fixture();f.journal.reserveFail=true;f.unknown();check(!f.events.contains("CREATE"),"journal failure prevents create");
        f=new Fixture();f.backend.dropAfterCreate=true;f.unknown();check(!f.events.contains("WRITE"),"revocation prevents write");
        f=new Fixture();f.source.bytes[0]=9;f.unknown();check(!f.events.contains("COMMIT"),"changed bytes never commit");
        f=new Fixture();f.source.length=5;f.unknown();check(!f.events.contains("COMMIT"),"truncation never commits");
        f=new Fixture();f.source.length=3;f.unknown();check(!f.events.contains("COMMIT"),"oversize never commits");
        f=new Fixture();f.backend.partial=true;f.unknown();check(!f.events.contains("COMMIT"),"partial consumer never commits");
        f=new Fixture();f.source.changed=true;f.unknown();check(!f.events.contains("COMMIT"),"installed state rechecked");
        f=new Fixture();f.backend.commit="Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]";f.unknown();
        f=new Fixture();f.backend.written="Failure";f.unknown();check(!f.events.contains("COMMIT"),"write failure never commits");
        f=new Fixture();f.backend.help="install-write [-S BYTES] SESSION_ID SPLIT_NAME [PATH|-]";
        check(f.run()==UpdaterShell.Status.NOT_SUPPORTED&&!f.journal.busy&&f.source.opened==0,"unsupported falls back before reservation");
        f=new Fixture();f.backend.allowed=false;check(f.run()==UpdaterShell.Status.NOT_SUPPORTED&&f.events.isEmpty(),"opt-in required");
        f=new Fixture();f.journal.deny=true;check(f.run()==UpdaterShell.Status.BUSY&&!f.events.contains("CREATE"),"barrier conflict");
        f=new Fixture();f.source.pkg="example.test;reboot";check(f.run()==UpdaterShell.Status.REFUSED&&f.events.isEmpty(),"shell injection rejected");
        f=new Fixture();f.source.hash="BAD";check(f.run()==UpdaterShell.Status.REFUSED,"bad digest rejected");
        f=new Fixture();f.source.length=UpdaterShell.MAX_BYTES+1;check(f.run()==UpdaterShell.Status.REFUSED,"bounded size");
        check(UpdaterShell.supportsStdin(new UpdaterShell.Reply(HELP.replace("[PATH|-]","[PATH | -]"),true)),"OEM whitespace");
        boolean rejected=false;try{new UpdaterShell.Reply(new String(new char[UpdaterShell.OUTPUT_LIMIT+1]),true);}catch(IllegalArgumentException e){rejected=true;}
        check(rejected,"bounded fake output too");
        File state=new File(args[0]);check(state.mkdirs(),"create private fake state");
        Context context=new Context(state);locking(context);reconciliation(context);activeEngine(context);
        System.out.println("UpdaterShellTest passed "+checks+" checks, fake transports only");
    }
}
