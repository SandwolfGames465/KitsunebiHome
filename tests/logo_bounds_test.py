from pathlib import Path
import subprocess,tempfile
src=Path(__file__).resolve().parents[1]/'src/com/android/cts/kitsunebihome/LiveGuide.java'
code=src.read_text();a=code.index('  static final java.util.concurrent.ThreadPoolExecutor logoWorker');b=code.index('  static final android.util.LruCache',a)
declaration=code[a:b]
harness='''import java.util.concurrent.*;
public class LogoBounds {
'''+declaration+'''
 public static void main(String[] args)throws Exception {
  CountDownLatch gate=new CountDownLatch(1),started=new CountDownLatch(4);
  Runnable task=()->{started.countDown();try{gate.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}};
  try{
   for(int i=0;i<500;i++)logoWorker.execute(task);
   if(!started.await(5,TimeUnit.SECONDS))throw new AssertionError("Workers did not start");
   if(logoWorker.getPoolSize()!=4||logoWorker.getLargestPoolSize()>4)throw new AssertionError("Unbounded threads");
   if(logoWorker.getQueue().size()!=256)throw new AssertionError("Unbounded queue");
   System.out.println("500 logo requests bounded to 4 workers and 256 queued jobs");
  }finally{gate.countDown();logoWorker.shutdownNow();}
 }
}'''
with tempfile.TemporaryDirectory() as d:
    p=Path(d)/'LogoBounds.java';p.write_text(harness)
    subprocess.run(['javac','--release','8','-d',d,str(p)],check=True)
    subprocess.run(['java','-cp',d,'LogoBounds'],check=True)
assert 'sizeOf(String key, Bitmap bitmap) { return bitmap.getByteCount(); }' in code
assert 'LruCache<String, Bitmap>(4 * 1024 * 1024)' in code
assert 'bytes.size() + read > MAX_LOGO_BYTES' in code and 'MAX_LOGO_BYTES = 2 * 1024 * 1024' in code
assert code.index('o.inJustDecodeBounds = true')<code.index('o.inJustDecodeBounds = false')
assert 'o.outWidth / o.inSampleSize > 128 || o.outHeight / o.inSampleSize > 128' in code
assert 'finally { if (cn != null) cn.disconnect(); }' in code
assert 'iv.isAttachedToWindow()' in code
assert 'new Thread(' not in code.split('static void loadLogo(',1)[1]
print('Logo byte cache, download cap, bounded decode, stale-view and connection cleanup verified')
