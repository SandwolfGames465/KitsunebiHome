"""Executes production persistence/menu callbacks and submit method with controlled UI doubles.
Real AndroidX integration, when available, is covered separately by Robolectric.
"""
from pathlib import Path
import subprocess, tempfile
repo=Path(__file__).resolve().parents[1]
src=repo/"src/com/android/cts/kitsunebihome"
main=(src/"MainActivity.java").read_text()
grid=(src/"HomeFavoritesGrid.java").read_text()
def method(code, signature):
    start=code.index(signature); body=code.index("{",start); depth=0
    for end in range(body,len(code)):
        depth+=(code[end]=="{")-(code[end]=="}")
        if depth==0:return code[start:end+1]
methods="\n".join(method(main,x) for x in [
"static String TextUtils_join(String[] a)","List<String> favApps()","void saveFavApps(List<String> l)",
"void removeHomeFavorite(String pkg)","void favMenu(final ApplicationInfo a)",
"void removeDockItem(int slot, String pkg)","void dockMenu(final ApplicationInfo a, final int slot)",
"void itemMenu(final ApplicationInfo a)","void itemMenu(final ApplicationInfo a, final int dockSlot)"])
submit=method(grid,"void submit(List<ApplicationInfo> fresh)")
java=r'''
import java.util.*;
class ApplicationInfo { String packageName; ApplicationInfo(String s){packageName=s;} String loadLabel(Object pm){return packageName;} }
class PackageManager {
 static class NameNotFoundException extends Exception {}
 ApplicationInfo getApplicationInfo(String s,int flags)throws NameNotFoundException {
  if(s.equals("missing"))throw new NameNotFoundException();return new ApplicationInfo(s);
 }
}
class Prefs{
 final Map<String,String> disk; Prefs(Map<String,String> d){disk=d;}
 String getString(String k,String v){return disk.containsKey(k)?disk.get(k):v;}
 Prefs edit(){return this;} Prefs putString(String k,String v){disk.put(k,v);return this;} void apply(){}
}
class DialogInterface{interface OnClickListener{void onClick(DialogInterface d,int w);}}
class OsdDialog {
 static String[] items; static DialogInterface.OnClickListener click;
 static class Builder {
  Builder(Object o){} Builder setTitle(Object s){return this;}
  Builder setItems(String[] o,DialogInterface.OnClickListener c){items=o;click=c;return this;} void show(){}
 }
 static void choose(String text){int at=Arrays.asList(items).indexOf(text);if(at<0)throw new AssertionError(text);click.onClick(null,at);}
}
class HiddenApps { static Set<String> get(Prefs p){return Collections.emptySet();} static void setHidden(Object c,String p,boolean h){} }
class Settings{static String ACTION_APPLICATION_DETAILS_SETTINGS="info";}
class Uri{static Object parse(String u){return u;}}
class Intent {static String ACTION_DELETE="del";Intent(String a,Object b){}}
class Toast {static int LENGTH_SHORT;static Toast makeText(Object a,String s,int i){return new Toast();}void show(){}}
class Entry {int clears;void clear(){clears++;}}
class RV {
 boolean computing; int notices; List<Runnable> queue=new ArrayList<Runnable>(); HomeFavoritesGrid owner;
 boolean isComputingLayout(){return computing;} void post(Runnable r){queue.add(r);} RV getAdapter(){return this;}
 void notifyDataSetChanged(){if(computing)throw new AssertionError("mutation during layout");notices++;}
 void drain(){int n=0;while(!queue.isEmpty()){if(++n>20)throw new AssertionError("queue stuck");queue.remove(0).run();}}
}
class HomeFavoritesGrid{
 List<ApplicationInfo> apps=new ArrayList<ApplicationInfo>(); Entry entry=new Entry(); Object entrySource;
 RV rv=new RV();int submission;
 '''+submit+r'''
}
class MainActivity{ static final int DOCK_MAX=16; int dockCols(){return 5;} String uninstallRequested; void requestUninstall(String p){uninstallRequested=p;}
 Prefs sp;String cur="home";HomeFavoritesGrid favGrid=new HomeFavoritesGrid();int selects;
 MainActivity(Map<String,String> d){sp=new Prefs(d);}
 PackageManager getPackageManager(){return new PackageManager();}void select(String s){selects++;}
 boolean isGame(ApplicationInfo a){return false;}void reportPrompt(ApplicationInfo a,String s){}
 void folderPick(ApplicationInfo a){}void startActivity(Intent i){}
 '''+methods+r'''
}
public class HomeRemovalHarness{
 static int checks;
 static void ok(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
 static String keys(HomeFavoritesGrid g){List<String> keys=new ArrayList<String>();for(ApplicationInfo a:g.apps)keys.add(a.packageName);return String.join(",",keys);}
 static MainActivity host(String home,String dock){Map<String,String>d=new HashMap<String,String>();d.put("homeApps",home);d.put("dock",dock);return new MainActivity(d);}
 static void visible(MainActivity a){List<ApplicationInfo> list=new ArrayList<ApplicationInfo>();for(String p:a.favApps())if(!p.equals("missing"))list.add(new ApplicationInfo(p));a.favGrid.submit(list);}
 public static void main(String[]args){
  for(String target:new String[]{"a","b","c"}){
   MainActivity a=host("a,b,c","a,,b,,,,,,,c");visible(a);
   a.favMenu(new ApplicationInfo(target));OsdDialog.choose("Remove from Home");
   ok(!a.favApps().contains(target),"saved key removed "+target);
   ok(!Arrays.asList(keys(a.favGrid).split(",")).contains(target),"adapter removed "+target);
   ok(a.favGrid.rv.notices==2,"adapter notified");
   ok(a.selects==0,"favorite removal does not rebuild focused root");
   MainActivity restart=new MainActivity(a.sp.disk);ok(!restart.favApps().contains(target),"restart persists");
   ok(a.sp.getString("dock","").equals("a,,b,,,,,,,c"),"Home removal leaves dock alone");
  }
  MainActivity only=host("a,a,a","");visible(only);only.removeHomeFavorite("a");
  ok(only.favApps().isEmpty()&&only.favGrid.apps.isEmpty(),"sole/legacy duplicate removal");
  only.removeHomeFavorite("absent");ok(only.favGrid.apps.isEmpty(),"repeat safe");
  MainActivity missing=host("missing,a","");visible(missing);missing.removeHomeFavorite("a");
  ok(missing.favApps().equals(Arrays.asList("missing"))&&missing.favGrid.apps.isEmpty(),"missing installed apps do not shift key removal");
  for(int slot:new int[]{0,4,9}){
   String[] cells=new String[10];Arrays.fill(cells,"keep");cells[slot]="target";
   MainActivity a=host("target",String.join(",",cells));
   a.dockMenu(new ApplicationInfo("target"),slot);
   ok(Arrays.asList(OsdDialog.items).containsAll(Arrays.asList("Remove from dock","Move to Games","Add to folder...","App info")),"dock retains existing actions");
   OsdDialog.choose("Remove from dock");
   String[] saved=a.sp.getString("dock","").split(",",-1);
   ok(saved.length==16&&saved[slot].isEmpty(),"slot cleared");
   for(int i=0;i<10;i++)if(i!=slot)ok(saved[i].equals("keep"),"other slot unchanged");
   ok(a.favApps().contains("target"),"dock removal leaves Home favorite");
   ok(new MainActivity(a.sp.disk).sp.getString("dock","").equals(String.join(",",saved)),"dock restart persists");
  }
  MainActivity stale=host("x","other,x,,,,,,,,");stale.removeDockItem(0,"x");
  ok(stale.sp.getString("dock","").equals("other,x,,,,,,,,"),"stale menu cannot remove replacement");
  stale.removeDockItem(-1,"x");stale.removeDockItem(16,"x");
  MainActivity duplicate=host("","x,x,,,,,,,,");duplicate.removeDockItem(1,"x");
  ok(duplicate.sp.getString("dock","").split(",",-1)[0].equals("x"),"duplicate package in another dock slot stays");
  HomeFavoritesGrid g=new HomeFavoritesGrid();g.apps.add(new ApplicationInfo("old"));g.entrySource=new Object();g.rv.computing=true;
  List<ApplicationInfo> next=new ArrayList<ApplicationInfo>();next.add(new ApplicationInfo("new"));g.submit(next);next.clear();
  ok(keys(g).equals("old")&&g.rv.notices==0,"layout defers data mutation as well as notification");
  ok(g.entrySource==null&&g.entry.clears>0,"pending focus cleared");
  g.rv.computing=false;g.rv.drain();ok(keys(g).equals("new")&&g.rv.notices==1,"immutable snapshot applied");
  g.rv.computing=true;g.submit(Arrays.asList(new ApplicationInfo("stale")));g.submit(Collections.<ApplicationInfo>emptyList());
  g.rv.computing=false;g.rv.drain();ok(g.apps.isEmpty()&&g.rv.notices==2,"latest submission wins, last item removal");
  System.out.println("Production Home/dock removal and submit checks passed: "+checks);
 }
}
'''
with tempfile.TemporaryDirectory() as tmp:
    path=Path(tmp)/"HomeRemovalHarness.java";path.write_text(java)
    subprocess.run(["javac","-nowarn","--release","8","-d",tmp,str(path)],check=True,timeout=20)
    subprocess.run(["java","-cp",tmp,"HomeRemovalHarness"],check=True,timeout=15)
assert "ad.setHasStableIds(false)" in grid
assert "a.cell(apps.get(0)" not in grid
assert "validPosition(pos)" in grid
assert 'dockMenu(dockApp, slot)' in main
assert 'performLongClick()' in (src/"RemoteActions.java").read_text()
assert 'KeyEvent.KEYCODE_BUTTON_START' in main and 'f.performLongClick()' in main
print("Static wiring guards passed, not a device input test")
