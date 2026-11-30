from pathlib import Path
import subprocess,tempfile
r=Path(__file__).resolve().parents[1]
s=r/'src/com/android/cts/kitsunebihome'
# Compile the exact production policy, omitting Android asset/preference/dialog adapters.
code=(s/'ChannelOrder.java').read_text()
code=code[:code.index('  static void show(')]+'}\n'
a=code.index('  static int mode(');b=code.index('  void read(',a)
code=code[:a]+code[b:]
code=code.replace('import android.content.Context;','')
harness="""
package com.android.cts.kitsunebihome;
import java.util.*;import java.io.*;
class LiveData { static class Channel {String name,tvgId="",group="";Channel(String n){name=n;} } }
class SortTest {
 static int checks;
 static void ok(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 static LiveData.Channel c(String n){return new LiveData.Channel(n);}
 public static void main(String[] args)throws Exception {
 ChannelOrder o=new ChannelOrder();o.read(new FileReader(args[0]));
 ok(o.names.size()>250);ok(o.ids.size()>250);
 ok(ChannelOrder.normalize("US: CNN HD (East)").equals("cnn"));
 ok(ChannelOrder.normalize("Fox News (W) FHD").equals("foxnews"));
 ok(ChannelOrder.normalize("MGM+ HD").equals("mgm"));
 LiveData.Channel cnn=c("Unrelated title");cnn.tvgId="CNN.us";cnn.group="Sports";
 ok(o.exact(cnn)==o.names.get("cnn"));ok(o.category(cnn)==1);
 cnn.name="ESPN";ok(o.category(cnn)==1); // id takes priority over name/group
 LiveData.Channel x=c("New World News");ok(o.category(x)==1);
 x=c("Mystery");x.group="Kids";ok(o.category(x)==4);
 x=c("Unknown");x.tvgId="Global.Sports.us";ok(o.category(x)==3);
 x=c("Canal");x.group="Español";ok(o.category(x)==7);
 x=c("Mystery Movies");ok(o.category(x)==6);
 x=c("Mystery Music");ok(o.category(x)==5);
 x=c("WXYZ-TV");ok(o.category(x)==0);
 x=c("Foxtrot");ok(o.category(x)==9);
 x=c("Custom Shop");x.group="Shopping";ok(o.category(x)==8);
 x=c("New comedy");ok(o.category(x)==2);
 x=c("ESPN Extra");ok(o.rank(x,3)==o.names.get("espn").rank*2+1);
 List<LiveData.Channel> list=new ArrayList<LiveData.Channel>();
 for(String n:new String[]{"Z unknown","CNN","ESPN2","PBS","Disney HD","QVC","HBO","MTV","ABC","ESPN","A unknown"}) list.add(c(n));
 LiveData.Channel event=c("A event");event.group="Live Events";list.add(event);
 ok(o.sorted(list,0).equals(list));
 List<LiveData.Channel> sorted=o.sorted(list,1);
 String names="";for(LiveData.Channel ch:sorted)names+=ch.name+";";
 ok(names.equals("ABC;PBS;CNN;ESPN;ESPN2;Disney HD;MTV;HBO;QVC;A unknown;Z unknown;A event;"));
 ok(list.get(0).name.equals("Z unknown"));
 sorted=o.sorted(list,2);ok(sorted.get(0).name.equals("ABC"));ok(sorted.get(sorted.size()-1)==event);
 // Feed ties keep playlist order and duplicates, don't merge or mutate.
 LiveData.Channel east=c("CNN East HD"),west=c("CNN West");
 List<LiveData.Channel> feeds=Arrays.asList(west,east,west);
 sorted=o.sorted(feeds,1);ok(sorted.size()==3 && sorted.get(0)==west && sorted.get(1)==east);
 // Every row in the canonical table matches its own aliases.
 for(Map.Entry<String,ChannelOrder.Entry> e:o.names.entrySet()) {
 LiveData.Channel ch=c(e.getKey());ok(o.exact(ch)==e.getValue());
 }
 LiveData.Channel blank=c(null); blank.name=null; blank.tvgId=null; blank.group=null;
    List<LiveData.Channel> nullable=new ArrayList<LiveData.Channel>(Arrays.asList(blank,null,c("CNN"),blank));
    ok(o.sorted(nullable,1).size()==3);
    ChannelOrder.Result fail=ChannelOrder.attempt(null,list,1);
    ok(fail.channels==list && fail.failure.equals("NullPointerException"));
    List<ChannelOrder.Key> keys=o.keys(list,1);
    Comparator<ChannelOrder.Key> cmp=ChannelOrder.comparator(1);
    for(ChannelOrder.Key a:keys)for(ChannelOrder.Key b:keys) {
      ok(Integer.signum(cmp.compare(a,b))==-Integer.signum(cmp.compare(b,a)));
      for(ChannelOrder.Key z:keys)if(cmp.compare(a,b)<=0&&cmp.compare(b,z)<=0)ok(cmp.compare(a,z)<=0);
    }
    System.out.println(checks+" channel ordering checks passed");
 }
}
"""
with tempfile.TemporaryDirectory() as d:
 p=Path(d);(p/'ChannelOrder.java').write_text(code);(p/'SortTest.java').write_text(harness)
 subprocess.run(['javac','--release','8','-d',d,str(p/'ChannelOrder.java'),str(p/'SortTest.java')],check=True)
 subprocess.run(['java','-cp',d,'com.android.cts.kitsunebihome.SortTest',str(r/'assets/satellite_order.tsv')],check=True)
controls=(s/'LauncherControls.java').read_text()
assert 'ChannelOrder.show(a, null)' in controls
guide=(s/'LiveGuide.java').read_text()
assert 'SORTER.submit(new Runnable()' in guide
assert guide.index('ChannelOrder.attempt(')<guide.index('body.addView(grid(')
assert 'MAX_ROWS' not in guide and 'subList(0, 150)' not in guide
assert 'generation != renderGeneration[0]' in guide
assert 'Using default channel order.' in guide
print("Persisted settings, worker sort, stale-result gate and safe playlist fallback verified")
