"""Offline parser/cache/actual Media.addOption handoff checks, not native HTTP playback.
Fixture sampled from doms9/iptv M3U8/TV.m3u8 on 2026-12-01 (419 entries).
All stream/logo/referrer URLs sanitized. Optional KITSUNEBI_PLAYLIST and
KITSUNEBI_XMLTV use private local snapshots; this test never fetches external URLs.
"""
from pathlib import Path
import ast, os, shutil, subprocess, tempfile
repo = Path(__file__).resolve().parents[1]
src = repo / "src/com/android/cts/kitsunebihome"
tree = ast.parse((repo / "tests/guide_loading_test.py").read_text())
files = next(ast.literal_eval(n.value) for n in tree.body if isinstance(n, ast.Assign)
             and any(isinstance(t, ast.Name) and t.id == "files" for t in n.targets))
files = {k: v for k, v in files.items() if not k.endswith("LoadingTest.java")}
files["org/videolan/libvlc/Media.java"] = r'''package org.videolan.libvlc;
public class Media {
 public final java.util.List<String> options=new java.util.ArrayList<String>();
 public void addOption(String option){options.add(option);}
}'''
files["com/android/cts/kitsunebihome/PlaylistHeadersTest.java"] = r'''package com.android.cts.kitsunebihome;
import java.io.*;import java.util.*;import android.content.Context;import org.videolan.libvlc.Media;
public class PlaylistHeadersTest {
 static int checks;
 static void ok(boolean b){checks++;if(!b)throw new AssertionError("header check "+checks);}
 static PlaybackRequest request(LiveData.Channel ch){return new PlaybackRequest(ch.url,ch);}
 static List<LiveData.Channel> parse(String s)throws Exception{return LiveData.parseM3u(new StringReader(s),0,new ArrayList<String>(),true);}
 static Media apply(PlaybackRequest r,boolean live){Media m=new Media();PlaybackMediaOptions.apply(m,r,live);return m;}
 static void handoff(LiveData.Channel ch){
  PlaybackRequest r=request(ch);Media m=apply(r,true);
  ok(m.options.contains(":http-user-agent="+r.userAgent)==!r.userAgent.isEmpty());
  ok(m.options.contains(":http-referrer="+r.referrer)==!r.referrer.isEmpty());
  for(String option:m.options)ok(!option.startsWith(":http-origin")&&!option.startsWith(":sout"));
 }
 public static void main(String[] args)throws Exception{
  String head="#EXTM3U\n#EXTINF:-1,One\n";
  List<LiveData.Channel> list=parse(head+
   "#eXtVlCoPt:HtTp-UsEr-AgEnT=First\n#EXTVLCOPT:HTTP-USER-AGENT=Entry UA\n"+
   "#EXTVLCOPT:HtTp-ReFeRrEr=https://entry.invalid/\n#EXTVLCOPT:HTTP-ORIGIN=https://origin.invalid\n"+
   "#EXTVLCOPT:sout=secret-do-not-execute\n#EXTVLCOPT:garbage\n"+
   "https://stream.invalid/one|uSeR-aGeNt=Pipe%20UA&rEfErEr=https%3A%2F%2Fpipe.invalid%2F&OrIgIn=https%3A%2F%2Fpipe-origin.invalid\n"+
   "#EXTVLCOPT:http-user-agent=must-not-leak\n#EXTINF:-1,Two\nhttps://stream.invalid/two\n");
  ok(list.size()==2);PlaybackRequest r=request(list.get(0));
  ok(r.userAgent.equals("Pipe UA")&&r.referrer.equals("https://pipe.invalid/"));
  ok(r.headers.get("origin").equals("https://pipe-origin.invalid"));
  ok(!r.options.containsKey("http-origin")&&r.warning().contains("header origin"));
  ok(!r.warning().contains("secret-do-not-execute")&&!r.warning().contains("https://"));
  ok(r.warning().contains("option sout")&&r.warning().contains("option garbage"));
  handoff(list.get(0));r=request(list.get(1));ok(r.options.isEmpty()&&r.headers.isEmpty());
  ok(apply(r,true).options.isEmpty());
  r=new PlaybackRequest("https://stream.invalid/no-pipe",list.get(0));
  ok(r.userAgent.equals("Entry UA")&&r.referrer.equals("https://entry.invalid/"));
  ok(r.headers.get("origin").equals("https://origin.invalid"));
  // Explicit JSON headers precede pipe headers but override EXTVLCOPT, independent of line order.
  list=parse(head+"#EXTHTTP:{\"USER-AGENT\":\"JSON UA\",\"Referer\":\"https://json.invalid/\"}\n"+
   "#EXTVLCOPT:http-user-agent=Entry UA\n#EXTVLCOPT:http-referrer=https://entry.invalid/\nhttps://stream.invalid/\n");
  r=request(list.get(0));ok(r.userAgent.equals("JSON UA")&&r.referrer.equals("https://json.invalid/"));handoff(list.get(0));
  // Malformed, empty, overlong and control-character values cannot inject options or headers.
  list=parse(head+"#EXTVLCOPT:http-user-agent=Safe UA\n#EXTVLCOPT:http-referrer=https://safe.invalid/\n"+
   "#EXTVLCOPT:!!!=bad\n#EXTVLCOPT:network-caching=-1\n#EXTVLCOPT:http-origin=evil\tvalue\n"+
   "https://stream.invalid/|User-Agent=evil%0D%0AX%3Ayes&Referer=&Origin=bad%00value\n");
  r=request(list.get(0));ok(r.userAgent.equals("Safe UA")&&r.referrer.equals("https://safe.invalid/"));
  ok(!r.options.containsKey("network-caching")&&!r.headers.containsKey("origin"));handoff(list.get(0));
  list=parse(head+"#EXTVLCOPT:http-user-agent="+String.join("",Collections.nCopies(4097,"x"))+"\n"+
   "#EXTVLCOPT:http-referrer\nhttps://stream.invalid/\n");
  ok(request(list.get(0)).options.isEmpty());
  list=parse(head+"#EXTVLCOPT:http-referer=https://alias.invalid/\n#EXTVLCOPT:network-caching=2345\nhttps://stream.invalid/\n");
  r=request(list.get(0));ok(r.referrer.equals("https://alias.invalid/"));
  ok(!apply(r,true).options.contains(":network-caching=2345"));ok(apply(r,false).options.contains(":network-caching=2345"));
  // A pipe override can independently replace one header without erasing the other.
  r=new PlaybackRequest("https://stream.invalid/|HTTP-USER-AGENT=Alias%20UA&HTTP-REFERRER=https%3A%2F%2Falias-pipe.invalid%2F",list.get(0));
  ok(r.userAgent.equals("Alias UA")&&r.referrer.equals("https://alias-pipe.invalid/"));
  LiveData.Channel capped=new LiveData.Channel();capped.userAgent="Entry UA";
  for(int i=0;i<63;i++)capped.headers.put("x-fixture-"+i,"value");
  r=new PlaybackRequest("https://stream.invalid/|USER-AGENT=Pipe%20At%20Cap&X-Extra=ignored",capped);
  ok(r.userAgent.equals("Pipe At Cap")&&r.headers.size()==64&&!r.headers.containsKey("x-extra"));
  Context c=new Context(new File(args[0]),new File(args[1]));c.prefs.put("live_m3u_0","https://fixture.invalid/TV.m3u8");
  for(int f=2;f<args.length;f++){
   if(args[f].isEmpty())continue;
   List<String> guides=new ArrayList<String>();
   list=LiveData.parseM3u(new FileReader(args[f]),0,guides,true);ok(!list.isEmpty()&&!guides.isEmpty());
   int ua=0,ref=0;for(LiveData.Channel ch:list){if(!ch.userAgent.isEmpty())ua++;if(!ch.referrer.isEmpty())ref++;handoff(ch);}
   LiveData.channels.clear();LiveData.progs.clear();LiveData.channels.addAll(list);LiveData.saveCache(c);LiveData.channels.clear();LiveData.loadCache(c);
   ok(LiveData.channels.size()==list.size());
   for(int i=0;i<list.size();i++){
    LiveData.Channel before=list.get(i),after=LiveData.channels.get(i);
    ok(before.userAgent.equals(after.userAgent)&&before.referrer.equals(after.referrer));
    ok(before.options.equals(after.options)&&before.headers.equals(after.headers));
    PlaybackRequest a=request(before),b=request(after);ok(a.options.equals(b.options)&&a.headers.equals(b.headers));handoff(after);
   }
   System.out.println("Snapshot entries="+list.size()+" UA="+ua+" referrer="+ref+"; cache and Media handoff passed");
  }
  // Replay the exact parsed snapshot through the real asynchronous fallback loader.
  // Only the header URL is rebased to localhost; stream URLs are never fetched.
  String selected=args[args.length-1].isEmpty()?args[2]:args[args.length-1];
  byte[] playlist=java.nio.file.Files.readAllBytes(new File(selected).toPath());
  String xml=System.getenv("KITSUNEBI_XMLTV");
  byte[] guide;
  if(xml!=null&&!xml.isEmpty())guide=java.nio.file.Files.readAllBytes(new File(xml).toPath());
  else {
   java.text.SimpleDateFormat stamp=new java.text.SimpleDateFormat("yyyyMMddHHmmss Z",Locale.US);
   String start=stamp.format(new Date(System.currentTimeMillis()-60000)),stop=stamp.format(new Date(System.currentTimeMillis()+3600000));
   StringBuilder text=new StringBuilder("<tv>");
   for(LiveData.Channel ch:LiveData.channels)text.append("<programme channel=\""+ch.tvgId+"\" start=\""+start+"\" stop=\""+stop+"\"><title>Fixture</title></programme>");
   guide=text.append("</tv>").toString().getBytes("UTF-8");
  }
  com.sun.net.httpserver.HttpServer server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
  String base="http://127.0.0.1:"+server.getAddress().getPort();
  byte[] replay=("#EXTM3U url-tvg=\""+base+"/TV.xml\""+new String(playlist,"UTF-8").replaceFirst("^[^\\r\\n]*","")).getBytes("UTF-8");
  server.createContext("/playlist",e->{e.sendResponseHeaders(200,replay.length);e.getResponseBody().write(replay);e.close();});
  server.createContext("/TV.xml",e->{e.sendResponseHeaders(200,guide.length);e.getResponseBody().write(guide);e.close();});
  server.createContext("/gone",e->{e.sendResponseHeaders(410,-1);e.close();});
  server.start();
  try{
   c.prefs.put("live_m3u_0",base+"/playlist");c.prefs.put("live_epg_0",base+"/gone");
   LiveData.channels.clear();LiveData.progs.clear();LiveData.ready=false;
   java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);LiveData.load(c,()->done.countDown());
   ok(done.await(30,java.util.concurrent.TimeUnit.SECONDS));ok(LiveData.ready&&!LiveData.loading);
   ok(LiveData.channels.size()==list.size()&&!LiveData.progs.isEmpty());
   ok(c.prefs.get("live_epg_0").equals(base+"/gone"));
   ok(LiveData.status.contains("guide user failed")&&LiveData.status.contains("guide header loaded"));
   ok(!LiveData.status.contains(base));for(LiveData.Channel ch:LiveData.channels)handoff(ch);
   System.out.println("HTTP 410 header-fallback replay and Media handoff passed entries="+LiveData.channels.size());
  }finally{server.stop(0);}

  if(xml!=null&&!xml.isEmpty()){
   Map<String,List<LiveData.Prog>> programs=new HashMap<String,List<LiveData.Prog>>();
   try(InputStream in=new FileInputStream(xml)){LiveData.parseXmltv(in,programs,new HashMap<String,String>());}
   ok(!programs.isEmpty());int matched=0;for(LiveData.Channel ch:LiveData.channels)if(programs.containsKey(ch.tvgId))matched++;
   ok(matched==LiveData.channels.size());System.out.println("Production XMLTV parser matched entries="+matched);
  }
  System.out.println(checks+" parser/cache/Media boundary checks passed (native wire playback not exercised)");
 }
}'''
with tempfile.TemporaryDirectory() as d:
    p=Path(d)
    for name,text in files.items():
        path=p/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text)
    for name in ["LiveData.java","PlaybackRequest.java","PlaybackMediaOptions.java","GuideLoadProgress.java","ChannelOrder.java","ChannelNumbers.java"]:
        shutil.copy(src/name,p/name)
    cp=os.environ.get("ANDROID_JSON_JAR","/usr/share/java/com.android.json.jar")+":"+str(repo/"sdk/android-36/android.jar")
    subprocess.run(["javac","--release","8","-cp",cp,"-d",d,*map(str,p.rglob("*.java"))],check=True)
    subprocess.run(["java","-cp",d+":"+cp,"com.android.cts.kitsunebihome.PlaylistHeadersTest",d,str(repo/"assets"),str(repo/"tests/fixtures/doms9-tv-headers.m3u"),os.environ.get("KITSUNEBI_PLAYLIST","")],check=True)
player=(src/"PlayerActivity.java").read_text()
assert "PlaybackMediaOptions.apply(media, request, live);" in player
assert player.index("PlaybackMediaOptions.apply(media, request, live);") < player.index("mp.setMedia(media);")
print("Player applies validated options to fresh Media before setMedia; no LibVLC global header mutation")
