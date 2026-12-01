"""Run the production loader against staged local HTTP fixtures and a host XML adapter."""
from pathlib import Path
import os,subprocess,tempfile,shutil
repo=Path(os.environ.get('GUIDE_HARNESS_REPO', str(Path(__file__).resolve().parents[1])));src=repo/'src/com/android/cts/kitsunebihome'
files={
'com/android/cts/kitsunebihome/ClockFormat.java':'package com.android.cts.kitsunebihome; final class ClockFormat {static java.text.SimpleDateFormat timeFormatter(android.content.Context c){return new java.text.SimpleDateFormat("h:mm a",java.util.Locale.US);}}',
# Only host platform boundaries are adapted. The loader, source identity,
# numbering, ordering, progress, and playback metadata classes below are real sources.
'android/content/res/AssetManager.java':r'''
package android.content.res;
import java.io.*;
public class AssetManager {
 final File root; public AssetManager(File root){this.root=root;}
 public InputStream open(String name)throws IOException{return new FileInputStream(new File(root,name));}
}''',
'android/content/Context.java':r'''
package android.content;
import java.util.*;import java.io.*;import java.lang.reflect.*;
public class Context {
 public final Map<String,Object> prefs=Collections.synchronizedMap(new HashMap<String,Object>());
 final File dir,assets;public Context(File d,File a){dir=d;assets=a;}
 public Context getApplicationContext(){return this;} public File getFilesDir(){return dir;}
 public android.content.res.AssetManager getAssets(){return new android.content.res.AssetManager(assets);}
 static Object copy(Object value){return value instanceof Set?new HashSet<Object>((Set<?>)value):value;}
 SharedPreferences.Editor editor(){
  final Map<String,Object> changes=new HashMap<String,Object>();final boolean[] clear={false};
  return (SharedPreferences.Editor)Proxy.newProxyInstance(SharedPreferences.Editor.class.getClassLoader(),new Class[]{SharedPreferences.Editor.class},
   (p,method,a)->{
    String name=method.getName();
    if(Arrays.asList("putString","putInt","putBoolean","putStringSet").contains(name)){changes.put((String)a[0],copy(a[1]));return p;}
    if(name.equals("remove")){changes.put((String)a[0],null);return p;}
    if(name.equals("clear")){clear[0]=true;return p;}
    if(name.equals("commit")||name.equals("apply")){
     synchronized(prefs){
      if(clear[0])prefs.clear();
      for(Map.Entry<String,Object> e:changes.entrySet())if(e.getValue()==null)prefs.remove(e.getKey());else prefs.put(e.getKey(),copy(e.getValue()));
     }
     changes.clear();clear[0]=false;return name.equals("commit")?Boolean.TRUE:null;
    }
    throw new UnsupportedOperationException("Editor."+name);
   });
 }
 public SharedPreferences getSharedPreferences(String s,int m){
  if(!s.equals("k"))throw new UnsupportedOperationException("Preference namespace "+s);
  return (SharedPreferences)Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),new Class[]{SharedPreferences.class},
   (p,method,a)->{
    String name=method.getName();
    if(name.equals("edit"))return editor();
    synchronized(prefs){
     if(name.equals("contains"))return prefs.containsKey(a[0]);
     if(name.equals("getAll")){Map<String,Object> out=new HashMap<String,Object>();for(Map.Entry<String,Object> e:prefs.entrySet())out.put(e.getKey(),copy(e.getValue()));return out;}
     if(Arrays.asList("getString","getStringSet","getInt","getBoolean").contains(name))return copy(prefs.containsKey(a[0])?prefs.get(a[0]):a[1]);
    }
    throw new UnsupportedOperationException("SharedPreferences."+name);
   });
 }
}''',
# ChannelOrder's settings dialog is outside this host loader acceptance test.
# Fail explicitly if it is accidentally reached, rather than replacing ordering logic.
'com/android/cts/kitsunebihome/OsdDialog.java':r'''
package com.android.cts.kitsunebihome;
final class OsdDialog {
 static class Builder {
  Builder(android.content.Context c){throw new UnsupportedOperationException("UI outside host loader test");}
  Builder setTitle(String s){throw new UnsupportedOperationException("UI outside host loader test");}
  Builder setSingleChoiceItems(String[] a,int i,android.content.DialogInterface.OnClickListener l){throw new UnsupportedOperationException("UI outside host loader test");}
  Builder setNegativeButton(String s,android.content.DialogInterface.OnClickListener l){throw new UnsupportedOperationException("UI outside host loader test");}
  void show(){throw new UnsupportedOperationException("UI outside host loader test");}
 }
}''',
'com/android/cts/kitsunebihome/LauncherSync.java':r'''
package com.android.cts.kitsunebihome;
final class LauncherSync {static void changed(android.content.Context c){throw new UnsupportedOperationException("UI outside host loader test");}}
''',
'android/util/Xml.java':r'''
package android.util;
import org.xmlpull.v1.XmlPullParser;import javax.xml.stream.*;import java.lang.reflect.*;
public class Xml {
 public static XmlPullParser newPullParser(){
  final XMLStreamReader[] reader={null};final int[] depth={0};
  return (XmlPullParser)Proxy.newProxyInstance(XmlPullParser.class.getClassLoader(),new Class[]{XmlPullParser.class},(proxy,m,a)->{
   String n=m.getName();XMLStreamReader r=reader[0];
   if(n.equals("setInput")){
    XMLInputFactory factory=XMLInputFactory.newFactory();
    factory.setProperty(XMLInputFactory.SUPPORT_DTD,false);factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
    reader[0]=factory.createXMLStreamReader((java.io.InputStream)a[0]);depth[0]=0;return null;
   }
   if(n.equals("getEventType"))return event(r.getEventType());
   if(n.equals("getDepth"))return depth[0];
   if(n.equals("next")){
    if(r.getEventType()==XMLStreamConstants.END_ELEMENT)depth[0]--;
    int next=r.next();if(next==XMLStreamConstants.START_ELEMENT)depth[0]++;
    return event(next);
   }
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
  server.createContext("/gone",e->{e.sendResponseHeaders(410,-1);e.close();});
  server.createContext("/redirect-playlist",e->{e.getResponseHeaders().add("Location","/dir/fallback.m3u");e.sendResponseHeaders(302,-1);e.close();});
  server.createContext("/dir/fallback.m3u",e->{try{
   byte[] text=("#EXTM3U url-tvg=\"../e0\"\n#EXTINF:-1 tvg-id=\"ch0\",Channel 0\nhttps://example.test/live\n").getBytes("UTF-8");
   e.sendResponseHeaders(200,text.length);e.getResponseBody().write(text);
  }finally{e.close();}});
  server.start();
  try{
   Context c=new Context(new File(args[0]),new File(args[1]));String base="http://127.0.0.1:"+server.getAddress().getPort();
   // Exercise the host preference boundary before production starts using it.
   android.content.SharedPreferences pref=c.getSharedPreferences("k",0);
   ok(!pref.contains("transaction"));ok(pref.getInt("transaction",17)==17);
   android.content.SharedPreferences.Editor edit=pref.edit().putInt("transaction",23).putBoolean("flag",true);
   ok(!pref.contains("transaction"));ok(edit.commit());ok(pref.getInt("transaction",0)==23&&pref.getBoolean("flag",false));
   pref.edit().remove("transaction").putBoolean("flag",false).apply();ok(!pref.contains("transaction")&&!pref.getBoolean("flag",true));
   // The actual bundled ordering table is available, not a fabricated sorting stub.
   ok(!ChannelOrder.bundled(c).names.isEmpty());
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
   for(LiveData.Channel ch:LiveData.channels){
    ok(ch.playlistSource.equals(LiveData.sourceKey(base+"/p"+ch.slot)));
    ok(ch.guideConfiguration.equals(LiveData.sourceKey(base+"/e"+ch.slot)));
    ok(LiveData.progs.get(ch.id).get(0).source.equals(LiveData.sourceKey(base+"/e"+ch.slot)));
   }
   for(int n:requests)ok(n==1);
   for(int i=1;i<=3;i++){final String p="Playlist "+i+"/3",x="XMLTV slot "+i+"/3";
    ok(stages.stream().anyMatch(s->s.startsWith(p)));ok(stages.stream().anyMatch(s->s.startsWith(x)));}

   // The done callback must observe the already-written EPG snapshot.
   File cache=new File(c.getFilesDir(),"live_cache.tsv");
   ok(cache.isFile());
   LiveData.channels.clear();LiveData.progs.clear();LiveData.loadCache(c);
   ok(LiveData.channels.size()==3&&LiveData.progs.size()==3);
   ok("Now".equals(LiveData.nowNext(LiveData.channels.get(0).id,System.currentTimeMillis())[0].title));
   // Simulate a fresh :player process with all statics cleared.
   LiveData.channels.clear();LiveData.progs.clear();
   LiveData.Channel rich=new LiveData.Channel();rich.id="rich";rich.slot=2;
   rich.name="日本語";rich.url="https://example.test/live|User-Agent=Pipe";rich.number="103.2";
   rich.userAgent="Agent";rich.referrer="https://ref.test/";
   rich.headers.put("X-Test","token");rich.options.put("network-caching","3000");
   rich.properties.put("inputstream","adaptive");rich.warning="test warning";
   // Null string fields used to break the entire cache write.
   rich.logo=null;rich.group=null;rich.tvgId=null;
   rich.playlistSource=LiveData.sourceKey(LiveData.m3u(c,rich.slot));
   rich.guideConfiguration=LiveData.sourceKey(LiveData.epg(c,rich.slot));
   // A current-version registry, including an absent channel's tombstone, wins over provider numbering.
   Map<String,Integer> registry=ChannelNumbers.parse(pref.getString("chanNumbers",""));
   registry.put("rich",943);registry.put("temporarily-absent",944);
   ok(pref.edit().putString("chanNumbers",ChannelNumbers.format(registry)).putInt("chanNumVer",ChannelNumbers.VERSION).commit());
   LiveData.channels.add(rich);LiveData.assignNumbers(c,LiveData.channels);
   final String canonicalNumber="943";ok(rich.number.equals(canonicalNumber));
   ok(pref.getInt("chanNumVer",0)==ChannelNumbers.VERSION);
   ok(ChannelNumbers.parse(pref.getString("chanNumbers","")).entrySet().containsAll(registry.entrySet()));
   long now=System.currentTimeMillis();
   LiveData.Prog current=new LiveData.Prog();current.start=now-60000;current.stop=now+60000;
   current.source=rich.guideConfiguration;
   current.title="日本語\nline\ttab \"quoted\"";
   LiveData.Prog next=new LiveData.Prog();next.start=current.stop;next.stop=now+36*3600000L;
   next.title="Next";next.source=rich.guideConfiguration;
   LiveData.progs.put(rich.id,Arrays.asList(current,next));LiveData.saveCache(c);
   byte[] complete=java.nio.file.Files.readAllBytes(cache.toPath());
   LiveData.channels.clear();LiveData.progs.clear();LiveData.loadCache(c);
   LiveData.Channel restored=LiveData.byId("rich");
   ok(restored!=null&&restored.slot==2&&restored.name.equals(rich.name));
   ok(restored.url.equals(rich.url)&&restored.number.equals(canonicalNumber));
   ok(restored.playlistSource.equals(rich.playlistSource)&&restored.guideConfiguration.equals(rich.guideConfiguration));
   ok(ChannelNumbers.parse(pref.getString("chanNumbers","")).entrySet().containsAll(registry.entrySet()));
   ok(restored.userAgent.equals(rich.userAgent)&&restored.referrer.equals(rich.referrer));
   ok(restored.headers.equals(rich.headers)&&restored.options.equals(rich.options));
   ok(restored.properties.equals(rich.properties)&&restored.warning.equals(rich.warning));
   ok(restored.logo.equals("")&&restored.group.equals("")&&restored.tvgId.equals(""));
   LiveData.Prog[] nn=LiveData.nowNext("rich",now);
   ok(nn[0].title.equals(current.title)&&nn[1].title.equals("Next"));
   ok(nn[0].source.equals(current.source)&&nn[1].source.equals(next.source));
   ok(nn[0].start==current.start&&nn[0].stop==current.stop&&nn[1].stop==next.stop);
   // A failed snapshot leaves the previous complete file untouched, and no temp files.
   current.title=String.join("",Collections.nCopies(4097,"x"));
   LiveData.progs.put("rich",Arrays.asList(current));LiveData.saveCache(c);
   ok(Arrays.equals(complete,java.nio.file.Files.readAllBytes(cache.toPath())));
   ok(c.getFilesDir().listFiles((dir,name)->name.endsWith(".tmp")).length==0);
   // Older 7, 10 and 11 column versions stay readable.
   String baseRow="old\t1\tLegacy\t\tgroup\tid\thttps://example.test/old";
   String legacyNumber=null;
   for(String suffix:new String[]{"","\t7\tUA\tREF","\t7\tUA\tREF\t{\"headers\":{\"X-Test\":\"old\"}}"}) {
    java.nio.file.Files.write(cache.toPath(),(baseRow+suffix+"\n").getBytes("UTF-8"));
    LiveData.channels.clear();LiveData.progs.clear();LiveData.loadCache(c);
    ok(LiveData.channels.size()==1&&LiveData.byId("old")!=null&&LiveData.progs.isEmpty());
    if(legacyNumber==null)legacyNumber=LiveData.byId("old").number;
    ok(!legacyNumber.isEmpty()&&!legacyNumber.equals("7"));
    ok(LiveData.byId("old").number.equals(legacyNumber));
    if(suffix.contains("headers"))ok("old".equals(LiveData.byId("old").headers.get("X-Test")));
   }
   // Corrupt optional EPG cannot erase otherwise playable cached channels.
   java.nio.file.Files.write(cache.toPath(),(baseRow+"\t7\tUA\tREF\t{}\tbad-json\n").getBytes("UTF-8"));
   LiveData.channels.clear();LiveData.progs.clear();LiveData.loadCache(c);
   ok(LiveData.byId("old")!=null&&LiveData.progs.isEmpty());
   // A deliberately replaced guide URL has no same-source old programmes to retain.
   c.prefs.put("live_epg_2",base+"/missing");
   CountDownLatch failedDone=new CountDownLatch(1);LiveData.load(c,()->failedDone.countDown());waitFor(failedDone);
   ok(LiveData.ready&&!LiveData.loading);ok(LiveData.channels.size()==3&&LiveData.progs.size()==2);
   ok(LiveData.status.contains("Slot 3 guide user failed"));
   // Real HTTP 410 and redirect-relative header resolution, with unchanged saved primary.
   c.prefs.put("live_m3u_0",base+"/redirect-playlist");c.prefs.put("live_epg_0",base+"/gone");
   c.prefs.put("live_m3u_1","");c.prefs.put("live_m3u_2","");
   CountDownLatch fallbackDone=new CountDownLatch(1);LiveData.load(c,()->fallbackDone.countDown());waitFor(fallbackDone);
   ok(LiveData.channels.size()==1&&LiveData.progs.size()==1);
   ok("Now".equals(LiveData.nowNext(LiveData.channels.get(0).id,System.currentTimeMillis())[0].title));
   ok(LiveData.progs.get(LiveData.channels.get(0).id).get(0).source.equals(LiveData.sourceKey(base+"/e0")));
   ok(LiveData.status.contains("Slot 1 guide user failed")&&LiveData.status.contains("Slot 1 guide header loaded"));
   ok(!LiveData.status.contains(base)&&c.prefs.get("live_epg_0").equals(base+"/gone"));
   System.out.println(checks+" staged HTTP/XMLTV loader checks passed (join, barrier, atomic publish, all slots, failure completion)");
  }finally{firstGate.countDown();xmlGate.countDown();server.stop(0);http.shutdownNow();}
 }
}'''
}
with tempfile.TemporaryDirectory() as d:
    p=Path(d)
    for n,text in files.items():
        f=p/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text)
    for n in ['LiveData.java','PlaybackRequest.java','GuideLoadProgress.java','ChannelOrder.java','ChannelNumbers.java']:shutil.copy(src/n,p/n)
    cp=os.environ.get('ANDROID_JSON_JAR','/usr/share/java/com.android.json.jar')+':'+str(repo/'sdk/android-36/android.jar')
    subprocess.run(['javac','--release','8','-cp',cp,'-d',d,*map(str,p.rglob('*.java'))],check=True)
    subprocess.run(['java','-cp',d+':'+cp,'com.android.cts.kitsunebihome.LoadingTest',d,str(repo/'assets')],check=True)
guide=(src/'LiveGuide.java').read_text()
assert 'LiveData.loadCache(a)' not in guide
assert 'if (!LiveData.ready || LiveData.loading)' in guide
assert guide.index('ChannelOrder.attempt(')<guide.index('body.addView(grid(')
assert 'if (LiveData.loading || !LiveData.ready)' in guide
assert '!rec.alive()' in guide and 'generation != renderGeneration[0]' in guide
print('Guide remains hidden through cache/load/sort; obsolete screen/result gates verified')
