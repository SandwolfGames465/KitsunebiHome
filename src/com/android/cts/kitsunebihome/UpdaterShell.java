package com.android.cts.kitsunebihome;

import java.io.*;
import java.security.MessageDigest;
import java.util.regex.*;

/** Typed single-base-APK engine. Backends never accept a caller's shell string or pathname. */
final class UpdaterShell {
    static final int OUTPUT_LIMIT=65536;
    static final long MAX_BYTES=512L*1024*1024;
    enum Status { SUCCESS, NOT_SUPPORTED, BUSY, REFUSED, UNKNOWN }
    enum Kind { HELP, CREATE, WRITE, COMMIT }
    static final class Operation {
        final Kind kind; final long size; final int session;
        private Operation(Kind k,long n,int id){kind=k;size=n;session=id;}
        /** Fixed IPC operation IDs. Never accept argv, command strings or filesystem paths. */
        static Operation decode(int id,long size,int session) {
            final Kind kind;
            switch(id){case 0:kind=Kind.HELP;break;case 1:kind=Kind.CREATE;break;
                case 2:kind=Kind.WRITE;break;case 3:kind=Kind.COMMIT;break;
                default:throw new IllegalArgumentException("Unknown install operation");}
            boolean sized=kind==Kind.CREATE||kind==Kind.WRITE;
            boolean sessioned=kind==Kind.WRITE||kind==Kind.COMMIT;
            if(sized?(size<1||size>MAX_BYTES):size!=0)
                throw new IllegalArgumentException("Invalid install size");
            if(sessioned?session<0:session!=-1)
                throw new IllegalArgumentException("Invalid install session");
            return new Operation(kind,size,session);
        }
        int wireId(){switch(kind){case HELP:return 0;case CREATE:return 1;
            case WRITE:return 2;case COMMIT:return 3;default:throw new AssertionError();}}
        String[] args() {
            switch(kind) {
                case HELP:return new String[]{"help"};
                case CREATE:return new String[]{"install-create","-r","-S",Long.toString(size)};
                case WRITE:return new String[]{"install-write","-S",Long.toString(size),Integer.toString(session),"base.apk","-"};
                case COMMIT:return new String[]{"install-commit",Integer.toString(session)};
                default:throw new AssertionError();
            }
        }
    }
    interface Source {
        String packageName(); long version(); long size(); String sha256();
        void recheck() throws Exception;
        InputStream open() throws Exception;
    }
    /** Must persist token, package, version, digest BEFORE create, then session BEFORE write.
     * unknown is intentionally not a release. null/hidden shell sessions are not terminal proof. */
    interface Journal {
        String reserve(Source source,String backend) throws Exception;
        boolean session(String token,int session) throws Exception;
        boolean success(String token) throws Exception;
    }
    interface Backend extends Closeable {
        String name(); boolean allowed();
        Reply execute(Operation operation,InputStream stdin) throws Exception;
    }
    static final class Reply {
        final String output; final boolean completed;
        Reply(String text,boolean complete){
            if(text==null||text.length()>OUTPUT_LIMIT)throw new IllegalArgumentException("Bounded output required");
            output=text;completed=complete;
        }
    }
    private static boolean success(Reply r) {
        return r!=null&&r.completed&&r.output.trim().equals("Success");
    }
    static boolean supportsStdin(Reply r) {
        if(r==null||!r.completed)return false;
        // Probe the actual device's fixed pm/cmd help, not SDK guesses. Whitespace differs by OEM.
        String s=r.output.replaceAll("\\s+"," ");
        return s.contains("install-create")&&s.contains("install-commit")
                &&Pattern.compile("install-write \\[-S BYTES\\] SESSION_ID SPLIT_NAME \\[PATH\\s*\\|\\s*-\\]").matcher(s).find()
                &&s.contains("read from stdin");
    }
    static int sessionId(Reply r) {
        if(r==null||!r.completed)return -1;
        Matcher m=Pattern.compile("Success: created install session \\[(\\d{1,10})\\]").matcher(r.output.trim());
        if(!m.matches())return -1;
        try{return Integer.parseInt(m.group(1));}catch(NumberFormatException e){return -1;}
    }
    static Status install(Source source,Backend backend,Journal journal) {
        String token=null;boolean reserving=false;
        try(Backend owned=backend) {
            if(source==null||backend==null||journal==null)return Status.REFUSED;
            if(!source.packageName().matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
                    ||source.version()<0||source.size()<=0||source.size()>MAX_BYTES
                    ||source.sha256()==null||!source.sha256().matches("[0-9a-f]{64}"))return Status.REFUSED;
            if(!backend.allowed())return Status.NOT_SUPPORTED;
            if(!supportsStdin(backend.execute(new Operation(Kind.HELP,0,-1),null)))return Status.NOT_SUPPORTED;
            source.recheck();
            // Open exactly once, before reservation, and retain the already verified owned inode.
            try(InputStream input=source.open()) {
                if(!backend.allowed())return Status.NOT_SUPPORTED;
                reserving=true;token=journal.reserve(source,backend.name());
                if(token==null)return Status.BUSY;
                if(!backend.allowed())return Status.UNKNOWN;
                int session=sessionId(backend.execute(new Operation(Kind.CREATE,source.size(),-1),null));
                if(session<0)return Status.UNKNOWN; // create may have happened even without output
                if(!journal.session(token,session)||!backend.allowed())return Status.UNKNOWN;
                DigestStream bytes=new DigestStream(input,source.size());
                Reply written=backend.execute(new Operation(Kind.WRITE,source.size(),session),bytes);
                if(written==null||!written.completed||!written.output.trim().matches("Success(?:: streamed [0-9]+ bytes)?"))return Status.UNKNOWN;
                if(!bytes.matches(source.sha256())||!backend.allowed())return Status.UNKNOWN;
                // A package may have been replaced or switched to Play while bytes were transferring.
                source.recheck();
                if(!backend.allowed())return Status.UNKNOWN;
                if(!success(backend.execute(new Operation(Kind.COMMIT,0,session),null)))return Status.UNKNOWN;
                return journal.success(token)?Status.SUCCESS:Status.UNKNOWN;
            }
        }catch(Exception|LinkageError e){return reserving?Status.UNKNOWN:Status.REFUSED;}
    }
    /** Rehash bytes actually sent; never commit a truncated, changed, oversized or partially read file. */
    private static final class DigestStream extends FilterInputStream {
        private final MessageDigest hash;private final long size;private long count;private boolean end;
        DigestStream(InputStream in,long n)throws Exception{super(in);size=n;hash=MessageDigest.getInstance("SHA-256");}
        public int read()throws IOException {byte[] b=new byte[1];int n=read(b,0,1);return n<0?-1:b[0]&255;}
        public int read(byte[] b,int off,int len)throws IOException {
            if(len==0)return 0;
            int n=in.read(b,off,(int)Math.min(len,size-count+1));
            if(n<0){end=true;return -1;}
            if(n==0)throw new IOException("No stream progress");
            if(count+n>size)throw new IOException("APK grew");
            count+=n;hash.update(b,off,n);return n;
        }
        boolean matches(String expected)throws IOException {
            if(count!=size)return false;
            if(!end&&read()!=-1)return false;
            byte[] d=hash.digest();StringBuilder s=new StringBuilder(64);
            for(byte b:d)s.append("0123456789abcdef".charAt((b&255)>>>4)).append("0123456789abcdef".charAt(b&15));
            return MessageDigest.isEqual(s.toString().getBytes("US-ASCII"),expected.getBytes("US-ASCII"));
        }
    }
}
