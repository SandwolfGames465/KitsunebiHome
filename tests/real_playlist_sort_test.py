"""Optional private real-playlist regression. Set KITSUNEBI_PLAYLIST to a local M3U.
No stream URLs, titles, headers or auth values are printed or saved to fixtures."""
from pathlib import Path
import ast,os,shutil,subprocess,tempfile
repo=Path(__file__).resolve().parents[1]
src=repo/'src/com/android/cts/kitsunebihome'
playlist=os.environ.get('KITSUNEBI_PLAYLIST')
if not playlist:
    print('Private playlist test skipped (set KITSUNEBI_PLAYLIST)')
    raise SystemExit(0)
code=(src/'ChannelOrder.java').read_text()
code=code[:code.index('  static void show(')]+'}\n'
a=code.index('  static int mode(');b=code.index('  void read(',a)
code=(code[:a]+'  static ChannelOrder bundled(android.content.Context c) { throw new IllegalStateException("no Android assets in JVM harness"); }\n'+code[b:]).replace('import android.content.Context;','')
harness=r'''package com.android.cts.kitsunebihome;import java.io.*;import java.util.*;
class RealSortTest {
 static int checks;
 static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args)throws Exception {
  ChannelOrder o=new ChannelOrder();o.read(new FileReader(args[0]));
  List<LiveData.Channel> channels=LiveData.parseM3u(new FileReader(args[1]),0,new ArrayList<String>());
  ok(!channels.isEmpty()); System.out.println("Private playlist parsed channels="+channels.size());
  List<LiveData.Channel> original=new ArrayList<LiveData.Channel>(channels);
  for(int mode=0;mode<=2;mode++){
   long t=System.nanoTime();List<LiveData.Channel> out=o.sorted(channels,mode);
   ok(out.size()==channels.size());ok(channels.equals(original));
   System.out.println("Mode="+mode+" count="+out.size()+" elapsed-ms="+(System.nanoTime()-t)/1000000);
   if(mode==0)continue;
   List<ChannelOrder.Key> keys=o.keys(channels,mode);
   Comparator<ChannelOrder.Key> cmp=ChannelOrder.comparator(mode);
   for(ChannelOrder.Key a:keys)for(ChannelOrder.Key b:keys)
     ok(Integer.signum(cmp.compare(a,b))==-Integer.signum(cmp.compare(b,a)));
   Random rng=new Random(20261129);
   for(int n=0;n<100000;n++){
    ChannelOrder.Key a=keys.get(rng.nextInt(keys.size())),b=keys.get(rng.nextInt(keys.size())),c=keys.get(rng.nextInt(keys.size()));
    if(cmp.compare(a,b)<=0&&cmp.compare(b,c)<=0)ok(cmp.compare(a,c)<=0);
   }
   for(int n=0;n<12;n++){
    List<LiveData.Channel> shuffled=new ArrayList<LiveData.Channel>(channels);
    Collections.shuffle(shuffled,rng);ok(o.sorted(shuffled,mode).size()==channels.size());
   }
  }
  ChannelOrder.Result failure=ChannelOrder.attempt(null,channels,1);
  ok(failure.channels==channels);ok(failure.failure.equals("NullPointerException"));
  for(LiveData.Channel ch:channels){ch.name=null;ch.tvgId=null;ch.group=null;}
  ok(o.sorted(channels,1).size()==channels.size());
  System.out.println(checks+" real-playlist contract/null/fallback/immutability checks passed");
 }
}'''
with tempfile.TemporaryDirectory() as d:
    p=Path(d);(p/'ChannelOrder.java').write_text(code);(p/'RealSortTest.java').write_text(harness)
    for name in ['LiveData.java','PlaybackRequest.java']:shutil.copy(src/name,p/name)
    tree=ast.parse((repo/'tests/player_test.py').read_text())
    ctx=next(ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='context' for t in n.targets))
    (p/'Context.java').write_text(ctx)
    # Dependency boundary only: this sort harness never formats a program timestamp.
    (p/'ClockFormat.java').write_text('package com.android.cts.kitsunebihome; class ClockFormat { static java.text.SimpleDateFormat timeFormatter(android.content.Context c){return new java.text.SimpleDateFormat("HH:mm");} }')
    cp='/usr/share/java/com.android.json.jar:'+str(repo/'sdk/android-36/android.jar')
    subprocess.run(['javac','--release','8','-cp',cp,'-d',d,*map(str,p.glob('*.java'))],check=True)
    subprocess.run(['java','-cp',d+':'+cp,'com.android.cts.kitsunebihome.RealSortTest',str(repo/'assets/satellite_order.tsv'),playlist],check=True)
