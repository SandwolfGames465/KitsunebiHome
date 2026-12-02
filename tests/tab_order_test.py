#!/usr/bin/env python3
import subprocess,tempfile
from pathlib import Path
repo=Path(__file__).resolve().parents[1]
d=repo/"src/com/android/cts/kitsunebihome"
t=tempfile.mkdtemp()
(Path(t)/"T.java").write_text('''package com.android.cts.kitsunebihome;import java.util.*;
public class T{static int n;static void eq(Object a,Object b){n++;if(!a.equals(b))throw new AssertionError(a+" != "+b);}
public static void main(String[] x){
eq(TabOrder.resolve(null,false,false,true).toString(),"[home, apps, games, livetv, files, widgets]");
eq(TabOrder.resolve(null,false,false,false).toString(),"[home, apps, games, livetv, files]");
eq(TabOrder.resolve(null,false,true,true).toString(),"[home, apps, games, livetv, files, recommendations, widgets]");
eq(TabOrder.resolve(TabOrder.LEGACY,false,false,true).toString(),"[home, books, video, games, apps, music, audiobooks, livetv, widgets]");
eq(TabOrder.resolve(TabOrder.LEGACY_NO_WIDGETS,false,false,false).toString(),"[home, books, video, games, apps, music, audiobooks, livetv]");
eq(TabOrder.resolve(TabOrder.LEGACY,true,false,true).toString(),"[home, books, video, games, apps, music, audiobooks, livetv, widgets]");
eq(TabOrder.resolve("home,music,w:3,widgets",false,false,true).toString(),"[home, music, w:3, widgets]");
eq(TabOrder.resolve("home,music,w:3,widgets",false,false,false).toString(),"[home, music]");
// Saved defaults may be deliberate, including when the marker is absent.
for(String tail:new String[]{"",",widgets",",recommendations",",recommendations,widgets"}){
 String old=TabOrder.PREVIOUS_DEFAULT+tail;
 eq(TabOrder.resolve(old,false,false,true,true).toString(),Arrays.asList(old.split(",")).toString());
 eq(TabOrder.resolve(old,true,false,true,true).toString(),Arrays.asList(old.split(",")).toString());
}
// Neither an absent marker nor an old-looking subset permits overwriting a custom layout.
for(String custom:new String[]{"home,apps,games,livetv,books,music,video,audiobooks","home,apps,livetv,games",TabOrder.PREVIOUS_DEFAULT+",photos", "home,notifications,documents,photos,apps", "home,files,apps"})
 for(boolean marker:new boolean[]{false,true})
  eq(TabOrder.resolve(custom,marker,false,true,true).toString(),Arrays.asList(custom.split(",")).toString());
eq(TabOrder.resolve(null,false,false,true,true,false).subList(0,4).toString(),"[home, apps, games, files]");
eq(TabOrder.resolve(null,false,false,true,true,true).subList(0,5).toString(),"[home, apps, games, livetv, files]");
eq(TabOrder.resolve(TabOrder.DEFAULT+",widgets",false,false,true).toString(),"[home, apps, games, livetv, files, widgets]");
for(int m=0;m<4;m++){boolean w=(m&1)!=0,r=(m&2)!=0;String sv="home,recommendations,music,w:7,apps,widgets";List<String> o=TabOrder.resolve(sv,true,true,w,r);
eq(o.contains("recommendations"),r);eq(o.contains("widgets"),w);eq(o.contains("w:7"),w);eq(o.contains("music")&&o.contains("apps"),true);
List<String> av=TabOrder.available(new ArrayList<String>(Arrays.asList("home")),w,r);eq(av.contains("recommendations"),r);eq(av.contains("widgets"),w);
List<String> full=TabOrder.resolve(sv,true,true,true,true);List<String> vis=new ArrayList<String>(o);Collections.reverse(vis);vis.remove("home");vis.add(0,"home");
List<String> mg=TabOrder.merge(full,vis,w,r);eq(mg.contains("recommendations"),true);eq(mg.contains("w:7"),true);eq(mg.contains("widgets"),true);eq(mg.size(),6);
eq(TabOrder.merge(full,o,w,r).toString(),full.toString());}
eq(TabOrder.merge(Arrays.asList("widgets","home","music"),Arrays.asList("home","music"),false,true).toString(),"[widgets, home, music]");
eq(TabOrder.merge(Arrays.asList("widgets","recommendations","w:2","home","music"),Arrays.asList("home","music"),false,false).toString(),"[widgets, recommendations, w:2, home, music]");
eq(TabOrder.merge(Arrays.asList("widgets","home","music"),Arrays.asList("home","music"),true,true).toString(),"[home, music]");
eq(TabOrder.merge(Arrays.asList("widgets","home","music"),Arrays.asList("music","home"),false,true).toString(),"[widgets, music, home]");
for(boolean w:new boolean[]{false,true})for(boolean r:new boolean[]{false,true}){
 List<String> fresh=TabOrder.resolve(null,false,false,w,r);
 List<String> addable=TabOrder.available(fresh,w,r);
 for(String media:new String[]{"books","music","video","audiobooks","documents"}){
  eq(fresh.contains(media),false);eq(addable.contains(media),true);
 }
}
int L=FocusPolicy.LEFT,R=FocusPolicy.RIGHT,U=FocusPolicy.UP,D=FocusPolicy.DOWN;
// 7 items, 3 cols: rows [0 1 2][3 4 5][6]
eq(FocusPolicy.move(0,7,3,L),FocusPolicy.STAY);eq(FocusPolicy.move(2,7,3,R),3);eq(FocusPolicy.move(6,7,3,R),FocusPolicy.STAY);
eq(FocusPolicy.move(1,7,3,U),FocusPolicy.EXIT_UP);eq(FocusPolicy.move(4,7,3,U),1);eq(FocusPolicy.move(4,7,3,D),6);
eq(FocusPolicy.move(6,7,3,D),FocusPolicy.EXIT_DOWN);eq(FocusPolicy.move(3,7,3,D),6);eq(FocusPolicy.move(5,7,3,D),6);eq(FocusPolicy.move(0,7,3,D),3);
eq(FocusPolicy.move(0,0,3,D),FocusPolicy.NONE);eq(FocusPolicy.move(9,7,3,D),FocusPolicy.NONE);eq(FocusPolicy.move(0,7,3,1),FocusPolicy.NONE);
// full walk down every column never drops focus before the end
for(int c=0;c<3;c++){int p=c;int g=0;while(true){int q=FocusPolicy.move(p,7,3,D);if(q<0){eq(q,FocusPolicy.EXIT_DOWN);break;}p=q;if(++g>10)throw new AssertionError("loop");}eq(p>=3,true);}
// rapid presses rebase on pending
FocusPolicy.Pending pe=new FocusPolicy.Pending();eq(pe.base(2),2);pe.set(5);eq(pe.base(2),5);
eq(pe.resolve(false),false);eq(pe.pos,5);eq(pe.resolve(true),true);pe.clear();eq(pe.base(2),2);
pe.set(9);for(int i=0;i<5;i++)pe.resolve(false);eq(pe.pos,-1);
System.out.println("TabOrder+FocusPolicy "+n+" checks pass");}}''')
subprocess.check_call(["javac","--release","8","-d",t,str(d/"TabOrder.java"),str(d/"FocusPolicy.java"),str(Path(t)/"T.java")])
subprocess.check_call(["java","-cp",t,"com.android.cts.kitsunebihome.T"])

a=(d/"AppsGrid.java").read_text()
assert "FocusPolicy.EXIT_DOWN) { pending.clear(); return null; }" in a
assert "if (!rv.hasFocus()) { pending.clear(); return; }" in a
assert "onViewDetachedFromWindow(View v) { pending.clear(); }" in a
print("Apps pending focus requests clear on exit, detach, and focus loss")
