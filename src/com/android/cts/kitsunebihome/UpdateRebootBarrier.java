package com.android.cts.kitsunebihome;

import android.util.AtomicFile;
import java.io.*;
import java.nio.channels.FileLock;
import java.security.MessageDigest;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Cross-process reservation, not a timeout lock. A lost installer result remains busy.
 * Keep the .lock inode forever. Every read/transition holds the OS lock; contention fails closed without waiting.
 * No session may be created before reserveInstall succeeds.
 */
final class UpdateRebootBarrier {
    enum Kind { IDLE, INSTALL, COUNTDOWN, PREPARED, UNKNOWN }
    static final class State {
        final Kind kind;
        final String token, backend, packageName;
        final long version;
        final int session;
        State(Kind k, String t, String b, String p, long v, int s) {
            kind=k; token=t; backend=b; packageName=p; version=v; session=s;
        }
        boolean busy() { return kind != Kind.IDLE; }
    }
    // Gate BEFORE opening any descriptor. POSIX may release our process lock when
    // any descriptor for this inode closes, even an overlapping tryLock failure.
    private static final ReentrantLock JVM_GATE = new ReentrantLock();
    private final File directory;
    private android.content.Context context;
    UpdateRebootBarrier(File directory) { this.directory=directory; }

    static UpdateRebootBarrier forContext(android.content.Context c) {
        UpdateRebootBarrier b=new UpdateRebootBarrier(new File(c.getNoBackupFilesDir(),"updater-barrier"));
        b.context=c.getApplicationContext()==null?c:c.getApplicationContext();return b;
    }

    State read() {
        if(JVM_GATE.isHeldByCurrentThread() || !JVM_GATE.tryLock()) return unknown();
        try {
            try (RandomAccessFile lock=lock(); FileLock held=lock.getChannel().tryLock()) {
                if(held==null) return unknown();
                return load();
            } catch (Exception e) { return unknown(); }
        } finally { JVM_GATE.unlock(); }
    }

    String reserveInstall(String backend, String packageName, long version) {
        if (backend==null || !(backend.equals("app") || backend.equals("adb") || backend.equals("root") || backend.equals("shizuku"))
                || packageName==null || !packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
                || version<0) return null;
        return reserve(new State(Kind.INSTALL, UUID.randomUUID().toString(),backend,packageName,version,-1));
    }
    String reserveCountdown() {
        return reserve(new State(Kind.COUNTDOWN,UUID.randomUUID().toString(),"","",0,-1));
    }
    private String reserve(State requested) { synchronized(BackendSetup.LOCK){
        if(context==null)return reserveOwned(requested);
        // Resolve a prior pre-dispatch interruption before accepting another operation.
        recoverSetup();
        if(read().busy())return null;
        BackendSetup.journal(context); // Initialize origin before taking the OS lock.
        if(JVM_GATE.isHeldByCurrentThread() || !JVM_GATE.tryLock())return null;
        try(RandomAccessFile lock=lock();FileLock held=lock.getChannel().tryLock()) {
            if(held==null || load().busy())return null;
            // PREPARED is durable proof that dispatch has not been authorized.
            save(new State(Kind.PREPARED,requested.token,requested.backend,requested.packageName,requested.version,-1));
            crash("prepared");
            if(!BackendSetup.reserve(context,requested)){save(terminal(requested.token));return null;}
            crash("journal");
            save(requested);
            crash("active");
            return requested.token;
        }catch(Exception unavailable){return null;}
        finally{JVM_GATE.unlock();}
    }}
    // Package-private injection point. Production has no hook and never catches simulated process death.
    interface CrashPoint { void at(String point); }
    static CrashPoint crashPoint;
    private static void crash(String point){if(crashPoint!=null)crashPoint.at(point);}
    /** Recover only durable non-dispatch or terminal receipts, never an active/unknown operation. */
    void recoverSetup(){synchronized(BackendSetup.LOCK){
        if(context==null || JVM_GATE.isHeldByCurrentThread() || !JVM_GATE.tryLock())return;
        try(RandomAccessFile lock=lock();FileLock held=lock.getChannel().tryLock()){
            if(held==null)return;
            State s=load();
            if(s.kind==Kind.PREPARED){
                save(terminal(s.token));
                BackendSetup.terminal(context,s.token);
            }else if(s.kind==Kind.IDLE && !s.token.isEmpty())BackendSetup.terminal(context,s.token);
        }catch(Exception unavailable){/* Preserve pinned state on unreadable storage. */}
        finally{JVM_GATE.unlock();}
    }}
    private String reserveOwned(State requested) {
        if(JVM_GATE.isHeldByCurrentThread() || !JVM_GATE.tryLock()) return null;
        try {
            try(RandomAccessFile lock=lock();FileLock held=lock.getChannel().tryLock()) {
                if(held==null) return null;
                if(load().busy()) return null;
                save(requested);
                return requested.token;
            } catch(Exception e) { return null; }
        } finally { JVM_GATE.unlock(); }
    }
    /** Persist immediately after create, before opening/writing/committing the session. */
    boolean recordSession(String token, int session) {
        if(session<0) return false;
        if(JVM_GATE.isHeldByCurrentThread() || !JVM_GATE.tryLock()) return false;
        try {
            try(RandomAccessFile lock=lock();FileLock held=lock.getChannel().tryLock()) {
                if(held==null) return false;
                State s=load();
                if(s.kind!=Kind.INSTALL || !same(s.token,token)
                        || (s.session!=-1 && s.session!=session)) return false;
                save(new State(s.kind,s.token,s.backend,s.packageName,s.version,session));
                return true;
            } catch(Exception e) { return false; }
        } finally { JVM_GATE.unlock(); }
    }
    /** Only a confirmed terminal installer result may call this, never timeout/null session. */
    boolean finishInstall(String token) { return release(token,Kind.INSTALL); }
    /** Compare the complete durable snapshot when reconciling a journal. */
    boolean finishInstall(State expected) { synchronized(BackendSetup.LOCK){
        boolean done=finishInstallOwned(expected);
        if(done&&context!=null)BackendSetup.terminal(context,expected.token);
        return done;
    }}
    private boolean finishInstallOwned(State expected) {
        if(expected==null || expected.kind!=Kind.INSTALL)return false;
        if(JVM_GATE.isHeldByCurrentThread() || !JVM_GATE.tryLock()) return false;
        try {
            try(RandomAccessFile lock=lock();FileLock held=lock.getChannel().tryLock()) {
            if(held==null)return false;
            State actual=load();
            if(actual.kind!=Kind.INSTALL || !same(actual.token,expected.token)
                    || !actual.backend.equals(expected.backend)
                    || !actual.packageName.equals(expected.packageName)
                    || actual.version!=expected.version || actual.session!=expected.session)return false;
            save(terminal(actual.token));crash("terminal");return true;
        }catch(Exception unavailable){return false;}
        } finally { JVM_GATE.unlock(); }
    }
    boolean cancelCountdown(String token) { return release(token,Kind.COUNTDOWN); }
    boolean ownsCountdown(String token) {
        State s=read(); return s.kind==Kind.COUNTDOWN && same(s.token,token);
    }
    private boolean release(String token,Kind expected) { synchronized(BackendSetup.LOCK){
        boolean done=releaseOwned(token,expected);
        if(done&&context!=null)BackendSetup.terminal(context,token);
        return done;
    }}
    private boolean releaseOwned(String token,Kind expected) {
        if(JVM_GATE.isHeldByCurrentThread() || !JVM_GATE.tryLock()) return false;
        try {
            try(RandomAccessFile lock=lock();FileLock held=lock.getChannel().tryLock()) {
                if(held==null) return false;
                State s=load();
                if(s.kind!=expected || !same(s.token,token)) return false;
                save(terminal(s.token));crash("terminal"); return true;
            } catch(Exception e) { return false; }
        } finally { JVM_GATE.unlock(); }
    }
    private RandomAccessFile lock() throws IOException {
        if(!directory.isDirectory() && !directory.mkdirs()) throw new IOException("barrier directory");
        return new RandomAccessFile(new File(directory,"update-reboot.lock"),"rw");
    }
    private AtomicFile file() { return new AtomicFile(new File(directory,"update-reboot.state")); }
    private State load() throws IOException {
        File base=new File(directory,"update-reboot.state");
        if(!base.exists() && !new File(base+".bak").exists() && !new File(base+".new").exists()) return idle();
        Properties p=new Properties();
        try(InputStream in=file().openRead()) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] bytes=new byte[512];int n;
            while((n=in.read(bytes))!=-1) {
                if(out.size()+n>4096) throw new IOException("barrier state too large");
                out.write(bytes,0,n);
            }
            p.load(new ByteArrayInputStream(out.toByteArray()));
        }
        try {
            if(!"1".equals(p.getProperty("schema"))) throw new IOException("barrier schema");
            Kind k=Kind.valueOf(p.getProperty("kind","UNKNOWN"));
            if(k==Kind.IDLE) {
                String receipt=p.getProperty("token","");
                if(!receipt.isEmpty()&&!receipt.matches("[a-f0-9-]{36}"))return unknown();
                return terminal(receipt);
            }
            if(k!=Kind.INSTALL && k!=Kind.COUNTDOWN && k!=Kind.PREPARED) return unknown();
            String token=p.getProperty("token","");
            if(!token.matches("[a-f0-9-]{36}")) return unknown();
            String backend=p.getProperty("backend",""), pkg=p.getProperty("package","");
            long version=Long.parseLong(p.getProperty("version"));
            int session=Integer.parseInt(p.getProperty("session"));
            if(version<0 || session < -1) return unknown();
            if(k==Kind.INSTALL && (!(backend.equals("app")||backend.equals("adb")||backend.equals("root")||backend.equals("shizuku"))
                    || !pkg.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))) return unknown();
            return new State(k,token,backend,pkg,version,session);
        } catch(RuntimeException bad) { return unknown(); }
    }
    private void save(State state) throws IOException {
        Properties p=new Properties();
        p.setProperty("schema","1");p.setProperty("kind",state.kind.name());
        p.setProperty("token",state.token);p.setProperty("backend",state.backend);
        p.setProperty("package",state.packageName);p.setProperty("version",Long.toString(state.version));
        p.setProperty("session",Integer.toString(state.session));
        AtomicFile f=file(); FileOutputStream out=null;
        try {
            out=f.startWrite(); p.store(out,null);out.getFD().sync();f.finishWrite(out);
        } catch(IOException | RuntimeException e) {
            if(out!=null)f.failWrite(out);throw e;
        }
    }
    private static boolean same(String a,String b) {
        try { return b!=null && MessageDigest.isEqual(a.getBytes("UTF-8"),b.getBytes("UTF-8")); }
        catch(UnsupportedEncodingException e) { throw new AssertionError(e); }
    }
    private static State terminal(String token) { return new State(Kind.IDLE,token,"","",0,-1); }
    private static State idle() { return new State(Kind.IDLE,"","","",0,-1); }
    private static State unknown() { return new State(Kind.UNKNOWN,"","","",0,-1); }
}
