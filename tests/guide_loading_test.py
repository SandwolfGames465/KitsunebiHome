"""Run the production loader against staged local HTTP fixtures and a host XML adapter."""
from pathlib import Path
import subprocess,tempfile,shutil
repo=Path(__file__).resolve().parents[1];src=repo/'src/com/android/cts/kitsunebihome'
files={
'android/content/Context.java':r'''
package android.content;
import java.util.*;import java.io.*;import java.lang.reflect.*;
public class Context {
 public final Map<String,Object> prefs=new HashMap<String,Object>();
 final File dir;public Context(File d){dir=d;}
 public Context getApplicationContext(){return this;} public File getFilesDir(){return dir;}
 public SharedPreferences getSharedPreferences(String s,int m){
  return (SharedPreferences)Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),new Class[]{SharedPreferences.class},
   (p,method,a)->{if(method.getName().equals("getString"))return prefs.containsKey(a[0])?prefs.get(a[0]):a[1];
    if(method.getName().equals("getStringSet"))return new HashSet<String>();
    throw new UnsupportedOperationException(method.getName());});
 }
}''',
'android/util/Xml.java':r'''
package android.util;
import org.xmlpull.v1.XmlPullParser;import javax.xml.stream.*;import java.lang.reflect.*;
public class Xml {
 public static XmlPullParser newPullParser(){
  final XMLStreamReader[] reader={null};
  return (XmlPullParser)Proxy.newProxyInstance(XmlPullParser.class.getClassLoader(),new Class[]{XmlPullParser.class},(proxy,m,a)->{
   String n=m.getName();XMLStreamReader r=reader[0];
   if(n.equals("setInput")){reader[0]=XMLInputFactory.newFactory().createXMLStreamReader((java.io.InputStream)a[0]);return null;}
   if(n.equals("getEventType"))return event(r.getEventType());
   if(n.equals("next"))return event(r.next());
   if(n.equals("nextText"))return r.getElementText();
   if(n.equals("getName"))return r.getLocalName();
   if(n.equals("getAttributeValue"))return r.getAttributeValue((String)a[0],(String)a[1]);
   throw new UnsupportedOperationException(n);
  });
 }
 static int event(int n){
  if(n==XMLStreamConstants.START_DOCUMENT)return XmlPullParser.START_DOCUMENT;
  if(n==XMLStreamConstants.END_DOCUMENT)return XmlPullParser.END_DOCUMENT;
  if(n==XMLStreamConstants.START_ELEMENT)return XmlPullParser.START_TAG;
  if(n==XMLStreamConstants.END_ELEMENT)return XmlPullParser.END_TAG;
  return XmlPullParser.TEXT;
 }
}''',
'com/android/cts/kitsunebihome/LoadingTest.java':r'''
package com.android.cts.kitsunebihome;
import android.content.Context;import java.io.*;import java.util.*;import java.util.concurrent.*;
import com.sun.net.httpserver.*;
public class LoadingTest {
 static int checks;static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 static void waitFor(CountDownLatch l)throws Exception{ok(l.await(10,TimeUnit.SECONDS));}
 public static void main(String[]args)throws Exception {
  HttpServer server=HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
  ExecutorService http=Executors.newCachedThreadPool();server.setExecutor(http);
  CountDownLatch started=new CountDownLatch(1),firstGate=new CountDownLatch(1),xmlStarted=new CountDownLatch(1),xmlGate=new CountDownLatch(1);
  int[] requests=new int[6];List<String> stages=Collections.synchronizedList(new ArrayList<String>());
  java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("yyyyMMddHHmmss Z",Locale.US);
  String start=fmt.format(new Date(System.currentTimeMillis()-60000)),stop=fmt.format(new Date(System.currentTimeMillis()+3600000));
  for(int i=0;i<3;i++){final int slot=i;
   server.createContext("/p"+i,e->{try{
    synchronized(requests){requests[slot]++;}
    if(slot==0){started.countDown();firstGate.await();}
    byte[] text=("#EXTM3U\n#EXTINF:-1 tvg-id=\"ch"+slot+"\",Channel "+slot+"\nhttps://example.test/live\n").getBytes("UTF-8");
    e.sendResponseHeaders(200,text.length);e.getResponseBody().write(text);
   }catch(Exception failure){throw new RuntimeException(failure);}finally{e.close();}});
   server.createContext("/e"+i,e->{try{
    synchronized(requests){requests[3+slot]++;}
    if(slot==2){xmlStarted.countDown();xmlGate.await();}
    byte[] text=("<tv><channel id=\"ch"+slot+"\"><display-name>Channel "+slot+"</display-name></channel><programme channel=\"ch"+slot+"\" start=\""+start+"\" stop=\""+stop+"\"><title>Now</title></programme></tv>").getBytes("UTF-8");
    e.sendResponseHeaders(200,text.length);e.getResponseBody().write(text);
   }catch(Exception failure){throw new RuntimeException(failure);}finally{e.close();}});
  }
  server.start();
  try{
   Context c=new Context(new File(args[0]));String base="http://127.0.0.1:"+server.getAddress().getPort();
   for(int i=0;i<3;i++){c.prefs.put("live_m3u_"+i,base+"/p"+i);c.prefs.put("live_epg_"+i,base+"/e"+i);}
   LiveData.Channel old=new LiveData.Channel();old.id="cached";old.name="Cached";old.url="https://example.test/cached";
   LiveData.channels.add(old);ok(!LiveData.ready);
   CountDownLatch done=new CountDownLatch(2);
   LiveData.Progress observer=new LiveData.Progress(){
    public void progress(String s){stages.add(s);if(!LiveData.loading||LiveData.ready)throw new AssertionError("Premature readiness");}
    public void done(){if(!LiveData.ready||LiveData.loading)throw new AssertionError("Incomplete");done.countDown();}
   };
   LiveData.load(c,observer);waitFor(started);
   LiveData.load(c,observer);firstGate.countDown();waitFor(xmlStarted);
   ok(LiveData.loading&&!LiveData.ready);ok(done.getCount()==2);
   ok(LiveData.channels.size()==1&&LiveData.channels.get(0)==old);ok(LiveData.progs.isEmpty());
   xmlGate.countDown();waitFor(done);
   ok(LiveData.ready&&!LiveData.loading);ok(LiveData.channels.size()==3&&LiveData.progs.size()==3);
   for(int n:requests)ok(n==1);
   for(int i=1;i<=3;i++){final String p="Playlist "+i+"/3",x="XMLTV slot "+i+"/3";
    ok(stages.stream().anyMatch(s->s.startsWith(p)));ok(stages.stream().anyMatch(s->s.startsWith(x)));}
   c.prefs.put("live_epg_2",base+"/missing");
   CountDownLatch failedDone=new CountDownLatch(1);LiveData.load(c,()->failedDone.countDown());waitFor(failedDone);
   ok(LiveData.ready&&!LiveData.loading);ok(LiveData.channels.size()==3&&LiveData.progs.size()==2);
   ok(LiveData.status.contains("Slot 3 guide failed"));
   System.out.println(checks+" staged HTTP/XMLTV loader checks passed (join, barrier, atomic publish, all slots, failure completion)");
  }finally{firstGate.countDown();xmlGate.countDown();server.stop(0);http.shutdownNow();}
 }
}'''
}
with tempfile.TemporaryDirectory() as d:
    p=Path(d)
    for n,text in files.items():
        f=p/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text)
    for n in ['LiveData.java','PlaybackRequest.java']:shutil.copy(src/n,p/n)
    cp='/usr/share/java/com.android.json.jar:'+str(repo/'sdk/android-36/android.jar')
    subprocess.run(['javac','--release','8','-cp',cp,'-d',d,*map(str,p.rglob('*.java'))],check=True)
    subprocess.run(['java','-cp',d+':'+cp,'com.android.cts.kitsunebihome.LoadingTest',d],check=True)
guide=(src/'LiveGuide.java').read_text()
assert 'LiveData.loadCache(a)' not in guide
assert 'if (!LiveData.ready || LiveData.loading)' in guide
assert guide.index('ChannelOrder.attempt(')<guide.index('body.addView(grid(')
assert 'if (LiveData.loading || !LiveData.ready)' in guide
assert 'screen != screenGeneration' in guide and 'generation != renderGeneration[0]' in guide
print('Guide remains hidden through cache/load/sort; obsolete screen/result gates verified')
