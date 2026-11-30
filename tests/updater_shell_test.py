"""Production engine, journal and reconciliation with fake Android/transport boundaries.
Never executes any installer/reboot command. OS lock probe is a real Python child process.
"""
from pathlib import Path
import subprocess, tempfile
repo = Path(__file__).resolve().parents[1]
stubs = {
'android/content/Context.java': """
package android.content;
public class Context {
 private final java.io.File dir;
 public Context(java.io.File d){dir=d;}
 public Context getApplicationContext(){return this;}
 public java.io.File getNoBackupFilesDir(){return dir;}
}
""",
'android/os/Process.java': """
package android.os; public class Process {public static int myUid(){return 10000;}}
""",
'android/util/AtomicFile.java': """
package android.util; import java.io.*;
public class AtomicFile {
 private final File f;
 public AtomicFile(File file){f=file;}
 public FileInputStream openRead()throws IOException{return new FileInputStream(f);}
 public FileOutputStream startWrite()throws IOException{return new FileOutputStream(new File(f+".new"));}
 public void finishWrite(FileOutputStream out){try{out.close();if(!new File(f+".new").renameTo(f))throw new IOException("rename");}catch(IOException e){throw new RuntimeException(e);}}
 public void failWrite(FileOutputStream out){try{out.close();}catch(IOException e){}new File(f+".new").delete();}
}
""",
'com/android/cts/kitsunebihome/UpdaterCandidate.java': """
package com.android.cts.kitsunebihome; import java.io.*; import java.util.*;
class UpdaterCandidate {
 String packageName="example.test",sha256;long versionCode=12,size=4;
 byte[][] currentSigners={{1}};
 static Installed next;static boolean unavailable;
 static class Installed {final long version;final String installer;final byte[][] signers;
 Installed(long v,String i,byte[][] s){version=v;installer=i;signers=s;}}
 static Installed installed(android.content.Context c,String p)throws IOException {if(unavailable)throw new IOException("PM unavailable");return next;}
 static Set<String> fingerprints(byte[][] signers)throws Exception {
 if(signers==null||signers.length==0)throw new IOException("no current signers");
 Set<String> pins=new TreeSet<>();for(byte[] s:signers){if(s==null||s.length==0)throw new IOException("empty signer");
 StringBuilder b=new StringBuilder();for(byte v:java.security.MessageDigest.getInstance("SHA-256").digest(s))b.append(String.format("%02x",v&255));pins.add(b.toString());}return pins;}
 void recheckInstalled(android.content.Context c){throw new AssertionError("No device operations");}
 InputStream openStream(){throw new AssertionError("No device operations");}
}
""",
'com/android/cts/kitsunebihome/AdbLoopback.java': """
package com.android.cts.kitsunebihome;
class AdbLoopback {static final String HOST="disabled";static final int PORT=0;static boolean authorized=false;
 static boolean enabled(android.content.Context c){return false;}
 static boolean unlocked(android.content.Context c){return false;}
 static Object key(android.content.Context c){throw new AssertionError("No ADB");}}
""",
'com/android/cts/kitsunebihome/RebootAccess.java': """
package com.android.cts.kitsunebihome;class RebootAccess {static final int ADB=1,ROOT=2;static boolean root(){return false;}}
""",
'dadb/Dadb.java': """
package dadb; public class Dadb implements AutoCloseable {
 public static Dadb create(String h,int p,Object k,int a,int b,boolean c){throw new AssertionError("No ADB");}
 public boolean supportsFeature(String s){throw new AssertionError("No ADB");}
 public AdbStream execCmd(String[] s){throw new AssertionError("No ADB");}
 public void close(){}
}
""",
'dadb/AdbStream.java': """
package dadb;public class AdbStream implements AutoCloseable {
 public static class Sink {public java.io.OutputStream outputStream(){throw new AssertionError("No ADB");} public void flush(){}}
 public static class Source {public java.io.InputStream inputStream(){throw new AssertionError("No ADB");}}
 public Sink getSink(){throw new AssertionError("No ADB");}
 public Source getSource(){throw new AssertionError("No ADB");}
 public void close(){}
}
"""
}
with tempfile.TemporaryDirectory(prefix='updater-shell-') as tmp:
    root = Path(tmp)
    generated = []
    for name, text in stubs.items():
        path = root/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        generated.append(str(path))
    source = repo/'src/com/android/cts/kitsunebihome'
    subprocess.check_call(['javac', '-J-Xmx128m', '-source', '8', '-target', '8', '-d', tmp,
        *generated, *[str(source/name) for name in
        ['UpdaterShell.java', 'UpdaterShellTransport.java', 'UpdateRebootBarrier.java']],
        str(repo/'tests/UpdaterShellTest.java')])
    subprocess.check_call(['java', '-Xmx64m', '-cp', tmp,
        'com.android.cts.kitsunebihome.UpdaterShellTest', str(root/'state')])
