package com.android.cts.kitsunebihome;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.nio.channels.FileLock;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;

/** Production shell adapters. No debugging enablement, root request, arbitrary shell, or staging.
 * Evidence inspected 2026-11-30 (chub has no dadb entry):
 * https://repo.maven.apache.org/maven2/dev/mobile/dadb/2.0.0/dadb-2.0.0-sources.jar
 * Dadb.kt installMultiple/execCmd and AdbStream.kt BufferedSource/BufferedSink API.
 * https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-14.0.0_r1/services/core/java/com/android/server/pm/PackageManagerShellCommand.java
 * blob e1f010f62232e0e7784ebf031f89f64b790a03c3, help documents install-write stdin.
 * The device help is still checked before reservation. No claim of hardware-tested installs.
 */
final class UpdaterShellTransport {
    private static final ThreadFactory THREADS=new ThreadFactory(){public Thread newThread(Runnable r){Thread t=new Thread(r,"updater-shell");t.setDaemon(true);return t;}};
    // One bounded transport worker. A stuck/uncancellable device never creates more workers or a queue.
    private static final ThreadPoolExecutor IO=new ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,new SynchronousQueue<Runnable>(),THREADS);
    static final long TIMEOUT_MS=120000;
    private UpdaterShellTransport(){}

    static UpdaterShell.Status install(final Context context,final UpdaterCandidate candidate,
                                        int capability,boolean rootExplicitlyRequested) {
        if(candidate==null)return UpdaterShell.Status.REFUSED;
        final Context c=context.getApplicationContext()!=null?context.getApplicationContext():context;
        UpdaterShell.Backend backend;
        if(capability==RebootAccess.ADB)backend=new Adb(c);
        else if(capability==RebootAccess.ROOT&&rootExplicitlyRequested)backend=new Root(c,true);
        else return UpdaterShell.Status.NOT_SUPPORTED;
        return installCandidate(c,candidate,backend);
    }

    /** Already authorized pinned Shizuku backend. Never select or retry a transport here. */
    static UpdaterShell.Status installAuthorized(Context c,UpdaterCandidate candidate,UpdaterShell.Backend backend){
        if(candidate==null||backend==null||!"shizuku".equals(backend.name())){
            if(backend!=null)try{backend.close();}catch(IOException ignored){}
            return UpdaterShell.Status.REFUSED;
        }
        return installCandidate(c,candidate,backend);
    }
    private static UpdaterShell.Status installCandidate(final Context c,final UpdaterCandidate candidate,UpdaterShell.Backend backend){
        return install(c,new UpdaterShell.Source(){
            public String packageName(){return candidate.packageName;}
            public long version(){return candidate.versionCode;}
            public long size(){return candidate.size;}
            public String sha256(){return candidate.sha256;}
            public void recheck()throws Exception{candidate.recheckInstalled(c);}
            public InputStream open()throws Exception{return candidate.openStream();}
        },backend,new Journal(c,candidate));
    }

    /** Whole invocation gate is distinct from short journal transitions. Never wait on contention. */
    static UpdaterShell.Status install(Context c,UpdaterShell.Source source,UpdaterShell.Backend backend,
                                       UpdaterShell.Journal journal) {
        try(EngineGuard held=EngineGuard.acquire(c)) {
            if(held==null){if(backend!=null)backend.close();return UpdaterShell.Status.BUSY;}
            return UpdaterShell.install(source,backend,journal);
        }catch(Exception|LinkageError unavailable){return UpdaterShell.Status.UNKNOWN;}
    }

    enum ReconcileStatus { IDLE, OTHER_OWNER, CONFIRMED_INSTALLED, UNKNOWN }

    /** Off-UI-thread app/boot/check recovery. No shell session queries and no history signers.
     * Missing, hidden, timed-out or inaccessible sessions are never completion evidence.
     */
    static ReconcileStatus reconcile(Context c) {
        try(EngineGuard engine=EngineGuard.acquire(c)) {
            if(engine==null)return ReconcileStatus.UNKNOWN;
            try(JournalGuard held=JournalGuard.acquire(c)) {
            if(held==null)return ReconcileStatus.UNKNOWN;
            UpdateRebootBarrier barrier=UpdateRebootBarrier.forContext(c);
            UpdateRebootBarrier.State expected=barrier.read();
            if(expected.kind==UpdateRebootBarrier.Kind.IDLE)return ReconcileStatus.IDLE;
            if(expected.kind!=UpdateRebootBarrier.Kind.INSTALL)return expected.kind==UpdateRebootBarrier.Kind.UNKNOWN
                    ?ReconcileStatus.UNKNOWN:ReconcileStatus.OTHER_OWNER;
            if(!shellBackend(expected.backend))return ReconcileStatus.OTHER_OWNER;
            ShellRecord record=readRecord(journalFile(c));
            if(!record.matches(expected)||!record.terminalSuccess||record.session<0)return ReconcileStatus.UNKNOWN;
            UpdaterCandidate.Installed installed=UpdaterCandidate.installed(c,record.packageName);
            if(!record.proves(installed))return ReconcileStatus.UNKNOWN;
            // Whole-state CAS under the barrier lock, not check-then-token-only release.
            return barrier.finishInstall(expected)?ReconcileStatus.CONFIRMED_INSTALLED:ReconcileStatus.UNKNOWN;
            }
        }catch(Exception|LinkageError e){return ReconcileStatus.UNKNOWN;}
    }

    private static AtomicFile journalFile(Context c) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(),"updater-shell-session.state"));
    }
    private static boolean shellBackend(String backend){return "adb".equals(backend)||"root".equals(backend)||"shizuku".equals(backend);}

    /** Stable whole-engine gate. Reconcile cannot run alongside a streaming/committing engine.
     * A timed-out transport may outlive this gate, so durable terminal success is ALSO mandatory.
     */
    private static final class EngineGuard implements Closeable {
        private static final ReentrantLock LOCAL=new ReentrantLock();
        final RandomAccessFile file;final FileLock lock;
        private EngineGuard(RandomAccessFile f,FileLock l){file=f;lock=l;}
        static EngineGuard acquire(Context c)throws IOException {
            if(LOCAL.isHeldByCurrentThread()||!LOCAL.tryLock())return null;
            RandomAccessFile f=null;boolean transferred=false;
            try {
                f=new RandomAccessFile(new File(c.getNoBackupFilesDir(),"updater-shell-engine.lock"),"rw");
                FileLock l=f.getChannel().tryLock();
                if(l==null)return null;
                EngineGuard guard=new EngineGuard(f,l);transferred=true;return guard;
            }catch(Exception unavailable){return null;}
            finally{if(!transferred){try{if(f!=null)f.close();}finally{LOCAL.unlock();}}}
        }
        public void close()throws IOException {
            try{lock.release();}finally{try{file.close();}finally{LOCAL.unlock();}}
        }
    }

    /** Stable inode, nonblocking cross-process lock. ALWAYS journal first, then barrier.
     * No monitor waits; contention/overlapping JVM locks fail closed immediately.
     */
    private static final class JournalGuard implements Closeable {
        // fcntl locks are process-owned. A losing thread must NEVER open/close this inode,
        // because close can drop another thread's active OS lock on the same file.
        private static final ReentrantLock LOCAL=new ReentrantLock();
        final RandomAccessFile file;final FileLock lock;
        private JournalGuard(RandomAccessFile f,FileLock l){file=f;lock=l;}
        static JournalGuard acquire(Context c)throws IOException {
            if(LOCAL.isHeldByCurrentThread()||!LOCAL.tryLock())return null;
            RandomAccessFile f=null;boolean transferred=false;
            try {
                f=new RandomAccessFile(new File(c.getNoBackupFilesDir(),"updater-shell-session.lock"),"rw");
                FileLock l=f.getChannel().tryLock();
                if(l==null)return null;
                JournalGuard guard=new JournalGuard(f,l);transferred=true;return guard;
            }catch(Exception unavailable){return null;}
            finally {
                if(!transferred){try{if(f!=null)f.close();}finally{LOCAL.unlock();}}
            }
        }
        public void close()throws IOException {
            try{lock.release();}finally{try{file.close();}finally{LOCAL.unlock();}}
        }
    }

    /** Immutable validated snapshot. Keep schema 1 compatible with existing sorted Set.toString pins. */
    static final class ShellRecord {
        final String token,backend,packageName,sha256;
        final long version,size;final int session;final Set<String> signers;final boolean terminalSuccess;
        ShellRecord(Properties p)throws IOException {
            try {
                java.util.Set<String> keys=new java.util.HashSet<>(java.util.Arrays.asList(
                        "schema","token","backend","package","version","sha256","size","session","currentSignerSha256"));
                terminalSuccess="success".equals(p.getProperty("terminal"));
                if(p.containsKey("terminal")){
                    if(!"success".equals(p.getProperty("terminal")))throw new IOException("Invalid terminal journal");
                    keys.add("terminal");
                }
                if(!p.keySet().equals(keys)||!"1".equals(p.getProperty("schema")))throw new IOException("Unknown journal schema");
                token=p.getProperty("token","");backend=p.getProperty("backend","");
                packageName=p.getProperty("package","");sha256=p.getProperty("sha256","");
                version=Long.parseLong(p.getProperty("version",""));
                size=Long.parseLong(p.getProperty("size",""));session=Integer.parseInt(p.getProperty("session",""));
                if(!token.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")||!shellBackend(backend)
                        ||!packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")||!sha256.matches("[a-f0-9]{64}")
                        ||version<0||size<=0||size>UpdaterShell.MAX_BYTES||session < -1)throw new IOException("Invalid shell journal");
                String encoded=p.getProperty("currentSignerSha256","");
                if(!encoded.matches("\\[[a-f0-9]{64}(, [a-f0-9]{64})*\\]"))throw new IOException("Invalid signer set");
                signers=new TreeSet<>();
                for(String pin:encoded.substring(1,encoded.length()-1).split(", ")) {
                    if(!signers.add(pin))throw new IOException("Duplicate signer pin");
                }
                if(!signers.toString().equals(encoded))throw new IOException("Noncanonical signer set");
            }catch(RuntimeException e){throw new IOException("Malformed shell journal",e);}
        }
        boolean matches(UpdateRebootBarrier.State s) {
            return s.kind==UpdateRebootBarrier.Kind.INSTALL&&token.equals(s.token)&&backend.equals(s.backend)
                    &&packageName.equals(s.packageName)&&version==s.version&&session==s.session;
        }
        boolean proves(UpdaterCandidate.Installed installed)throws Exception {
            return installed!=null&&installed.version==version&&!"com.android.vending".equals(installed.installer)
                    &&signers.equals(UpdaterCandidate.fingerprints(installed.signers));
        }
    }
    private static ShellRecord readRecord(AtomicFile file)throws IOException {
        return new ShellRecord(readProperties(file));
    }
    private static Properties readProperties(AtomicFile file)throws IOException {
        try(InputStream in=file.openRead()) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[512];int n;
            while((n=in.read(buffer))!=-1){
                if(n==0||out.size()+n>4096)throw new IOException("Unbounded shell journal");
                out.write(buffer,0,n);
            }
            Properties p=new Properties(){
                @Override public synchronized Object put(Object key,Object value){
                    if(containsKey(key))throw new IllegalArgumentException("Duplicate journal key");
                    return super.put(key,value);
                }
            };
            p.load(new ByteArrayInputStream(out.toByteArray()));
            // Duplicate rejection applies only while parsing. Runtime transitions replace fields.
            Properties mutable=new Properties();mutable.putAll(p);return mutable;
        }
    }

    /** Each transition takes the journal lock BEFORE touching the shared barrier.
     * Any crash/persistence failure leaves the reservation busy, never inferred finished.
     */
    static final class Journal implements UpdaterShell.Journal {
        private final Context context;private final UpdateRebootBarrier barrier;
        private final AtomicFile file;private final String signerPins;
        Journal(Context c,UpdaterCandidate candidate){
            String pins;try{pins=UpdaterCandidate.fingerprints(candidate.currentSigners).toString();}
            catch(Exception e){throw new IllegalArgumentException("Current signer pins required",e);}
            signerPins=pins;context=c;barrier=UpdateRebootBarrier.forContext(c);file=journalFile(c);
        }
        public String reserve(UpdaterShell.Source candidate,String backend)throws Exception {
            try(JournalGuard held=JournalGuard.acquire(context)) {
                if(held==null)return null;
                String token=barrier.reserveInstall(backend,candidate.packageName(),candidate.version());
                if(token==null)return null;
                Properties state=new Properties();state.setProperty("schema","1");state.setProperty("token",token);
                state.setProperty("backend",backend);state.setProperty("package",candidate.packageName());
                state.setProperty("version",Long.toString(candidate.version()));state.setProperty("sha256",candidate.sha256());
                state.setProperty("size",Long.toString(candidate.size()));state.setProperty("session","-1");
                state.setProperty("currentSignerSha256",signerPins);
                new ShellRecord(state);save(state);return token;
            }
        }
        public boolean session(String token,int session)throws Exception {
            if(token==null||session<0)return false;
            try(JournalGuard held=JournalGuard.acquire(context)) {
                if(held==null)return false;
                Properties state=readProperties(file);ShellRecord record=new ShellRecord(state);
                UpdateRebootBarrier.State expected=barrier.read();
                if(!token.equals(record.token)||!record.matches(expected)
                        ||(record.session!=-1&&record.session!=session))return false;
                if(!barrier.recordSession(token,session))return false;
                state.setProperty("session",Integer.toString(session));save(state);return true;
            }
        }
        public boolean success(String token)throws Exception {
            if(token==null)return false;
            try(JournalGuard held=JournalGuard.acquire(context)) {
                if(held==null)return false;
                Properties state=readProperties(file);ShellRecord record=new ShellRecord(state);
                UpdateRebootBarrier.State expected=barrier.read();
                if(!token.equals(record.token)||!record.matches(expected)||record.session<0)return false;
                // Only the engine's positively completed commit reaches this point. Persist before
                // release so recovery never mistakes an external installation for our completion.
                state.setProperty("terminal","success");save(state);
                return barrier.finishInstall(expected);
            }
        }
        private void save(Properties state)throws IOException {
            ByteArrayOutputStream encoded=new ByteArrayOutputStream();state.store(encoded,null);
            if(encoded.size()>4096)throw new IOException("Shell journal too large");
            FileOutputStream out=null;
            try{out=file.startWrite();out.write(encoded.toByteArray());out.getFD().sync();file.finishWrite(out);}
            catch(IOException|RuntimeException e){if(out!=null)file.failWrite(out);throw e;}
        }
    }

    /** Only an immutable operation generated by the engine can reach either adapter. */
    private abstract static class Bounded implements UpdaterShell.Backend {
        volatile boolean closed;
        private AutoCloseable resource;
        synchronized void attach(AutoCloseable r)throws Exception{
            if(closed){r.close();throw new IOException("Transport cancelled");}resource=r;
        }
        synchronized void clear(){AutoCloseable r=resource;resource=null;if(r!=null)try{r.close();}catch(Exception ignored){}}
        public void close(){closed=true;clear();}
        abstract UpdaterShell.Reply run(UpdaterShell.Operation op,InputStream bytes)throws Exception;
        public UpdaterShell.Reply execute(final UpdaterShell.Operation op,final InputStream bytes)throws Exception {
            if(!allowed())throw new IOException("Capability unavailable");
            Future<UpdaterShell.Reply> future=IO.submit(new Callable<UpdaterShell.Reply>(){
                public UpdaterShell.Reply call()throws Exception {
                    if(!allowed())throw new IOException("Capability revoked");
                    try{return run(op,bytes);}finally{clear();}
                }
            });
            try{return future.get(TIMEOUT_MS,TimeUnit.MILLISECONDS);}
            catch(Exception e){close();future.cancel(true);throw e;}
        }
    }
    private static final class Adb extends Bounded {
        private final Context context;
        Adb(Context c){context=c;}
        public String name(){return "adb";}
        public boolean allowed(){return !closed&&BackendSetup.matches(context,BackendHandoff.Provider.ADB)&&AdbLoopback.enabled(context)&&AdbLoopback.authorized&&AdbLoopback.unlocked(context);}
        UpdaterShell.Reply run(UpdaterShell.Operation op,InputStream bytes)throws Exception {
            // Existing trusted loopback identity and port only. No discover, tcpip, root or grants.
            final dadb.Dadb adb=dadb.Dadb.create(AdbLoopback.HOST,AdbLoopback.PORT,AdbLoopback.key(context),700,1500,false);
            attach(adb);
            if(!allowed()||!adb.supportsFeature("cmd"))return new UpdaterShell.Reply("",false);
            String[] args=scopedArgs(op);String[] command=new String[args.length+1];command[0]="package";
            System.arraycopy(args,0,command,1,args.length);
            // dadb 2.0.0 Dadb.kt installMultiple does exactly this stdin exchange. Avoid install(),
            // whose fallback stages a file. execCmd returns AdbStream with BufferedSink/Source.
            try(dadb.AdbStream stream=adb.execCmd(command)) {
                if(!allowed())throw new IOException("Capability revoked");
                if(bytes!=null)copy(bytes,stream.getSink().outputStream());
                stream.getSink().flush();
                return new UpdaterShell.Reply(read(stream.getSource().inputStream()),true);
            }
        }
    }
    private static final class Root extends Bounded {
        private final Context context;private final boolean requested;
        Root(Context c,boolean explicit){context=c;requested=explicit;}
        public String name(){return "root";}
        public boolean allowed(){return !closed&&BackendSetup.matches(context,BackendHandoff.Provider.ROOT)&&requested&&RebootAccess.root()&&AdbLoopback.unlocked(context);}
        UpdaterShell.Reply run(UpdaterShell.Operation op,InputStream bytes)throws Exception {
            // A successful existing UID-0 capability is required. This never calls probeRoot().
            StringBuilder command=new StringBuilder("pm");for(String arg:scopedArgs(op))command.append(' ').append(arg);
            final java.lang.Process p=new ProcessBuilder("su","-c",command.toString()).redirectErrorStream(true).start();
            attach(new AutoCloseable(){public void close(){p.destroy();try{p.getInputStream().close();}catch(IOException ignored){}try{p.getOutputStream().close();}catch(IOException ignored){}}});
            if(!allowed())throw new IOException("Capability revoked");
            try(OutputStream stdin=p.getOutputStream()){if(bytes!=null)copy(bytes,stdin);}
            String output=read(p.getInputStream());return new UpdaterShell.Reply(output,p.waitFor()==0);
        }
    }
    private static String[] scopedArgs(UpdaterShell.Operation op) {
        String[] args=op.args();
        if(op.kind!=UpdaterShell.Kind.CREATE)return args;
        // pm defaults to all users. Restrict updates to the caller's Android user.
        String[] scoped=new String[args.length+2];System.arraycopy(args,0,scoped,0,args.length);
        scoped[args.length]="--user";scoped[args.length+1]=Integer.toString(android.os.Process.myUid()/100000);
        return scoped;
    }
    private static void copy(InputStream input,OutputStream output)throws IOException {
        byte[] buffer=new byte[32768];int n;
        while((n=input.read(buffer))!=-1){if(n==0)throw new IOException("No stream progress");output.write(buffer,0,n);}
        output.flush();
    }
    private static String read(InputStream input)throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[4096];int n;
        while((n=input.read(buffer))!=-1){if(n==0)throw new IOException("No output progress");if(out.size()+n>UpdaterShell.OUTPUT_LIMIT)throw new IOException("Too much command output");out.write(buffer,0,n);}
        return out.toString("UTF-8");
    }
}
