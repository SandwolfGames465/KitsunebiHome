"""Executes production persistence/menu callbacks and submit method with controlled UI doubles.
The current submit, IconGrid reload, layout/cache and eligibility bodies execute unchanged.
Only Android drawing, event and package-manager boundaries are controlled here.
Actual AndroidX/IconGrid reflow remains covered by icon_physics_activity_test.py.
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
"void itemMenu(final ApplicationInfo a)","void itemMenu(final ApplicationInfo a, final int dockSlot)",
"void iconMenu(final IconLayout.Item item, final String container, final View view)"])
submit=method(grid,"void submit(List<ApplicationInfo> fresh)")
icon_grid=(src/"IconGrid.java").read_text()
surface=(src/"IconSurface.java").read_text()
drag=(src/"IconDrag.java").read_text()
# Preserve production algorithms. These two names only alias Android drawing
# types to the explicit no-render boundary types declared in this host fixture.
def drawing_types(text):
    return text.replace("android.graphics.RectF","RectF").replace("android.view.ViewTreeObserver","ViewTreeObserver")
reload= drawing_types(method(icon_grid,"void reload()"))
surface_methods="\n".join(drawing_types(method(surface,x)) for x in [
    "List<IconLayout.Item> model()","boolean eligible(IconLayout.Item i)",
    "Map<String,RectF> capture()","void animateAfter(final Map<String,RectF> old)"])
layout_method=method(drag,"IconLayout.State layout()")
source_method=method(drag,"boolean isSource(String id)")
header_methods=method(icon_grid,"int headerCount()")+method(icon_grid,"int adapterPosition(int iconPosition)")
# The entire production IconLayout class, not a second implementation of it.
layout_source="\n".join(line for line in (src/"IconLayout.java").read_text().splitlines()
    if not line.startswith("package ") and not line.startswith("import "))

java=r'''
import java.util.*;
// There are deliberately no mounted/drawn children in this isolated fixture.
// Geometry and springs fail loudly if accidentally reached; their real Android
// integration remains the job of icon_physics_activity_test.py.
class RectF {float left,top;}
class ViewTreeObserver {
 interface OnPreDrawListener {boolean onPreDraw();}
 final List<OnPreDrawListener> listeners=new ArrayList<OnPreDrawListener>();
 void addOnPreDrawListener(OnPreDrawListener l){listeners.add(l);}
 boolean isAlive(){return true;}void removeOnPreDrawListener(OnPreDrawListener l){listeners.remove(l);}
}
class View {
 final ViewTreeObserver observer=new ViewTreeObserver();
 ViewTreeObserver getViewTreeObserver(){return observer;}
 void setAlpha(float alpha){throw new AssertionError("no mounted view in host fixture");}
}
class Springs {void rebase(View v,float x,float y){throw new AssertionError("no drawn view in host fixture");}}
class IconGrid {
 final MainActivity a;final HomeFavoritesGrid home;final RV rv,adapter;final View header;
 final String container=IconLayout.HOME;
 final List<IconLayout.Item> visible=new ArrayList<IconLayout.Item>();
 final Springs springs=new Springs();boolean destroyed;int refresh;
 IconGrid(MainActivity a,HomeFavoritesGrid home){this(a,home,null);}
 IconGrid(MainActivity a,HomeFavoritesGrid home,View header){this.a=a;this.home=home;rv=home.rv;adapter=rv;this.header=header;}
 RV root(){return rv;}View view(String id){return null;}
 static RectF visual(View v){throw new AssertionError("no mounted geometry");}
 static RectF bounds(View v){throw new AssertionError("no mounted geometry");}
 '''+header_methods+reload+surface_methods+r'''
}
class Physics extends IconGrid {
 int reloads;final List<List<String>> observed=new ArrayList<List<String>>();
 Physics(MainActivity a,HomeFavoritesGrid owner){super(a,owner);}
 // Record around the REAL reload rather than replace its list/update behavior.
 @Override void reload(){reloads++;super.reload();List<String> snapshot=new ArrayList<String>();for(ApplicationInfo a:home.apps)snapshot.add(a.packageName);observed.add(snapshot);}
}
class Icons {
 final MainActivity a;int starts;View last;Icons(MainActivity a){this.a=a;}
 IconLayout.State cached,draft;String cachedSig="",catalogSig="",itemId;
 final List<String> catalog=new ArrayList<String>();boolean active,settling;
 void beginRemote(View v){starts++;last=v;}void cancel(){throw new AssertionError("unexpected missing package");}
 '''+layout_method+source_method+r'''
}
interface SharedPreferences {
 Map<String,?> getAll();String getString(String k,String fallback);
 boolean getBoolean(String k,boolean fallback);Set<String> getStringSet(String k,Set<String> fallback);
 Editor edit();interface Editor {Editor putString(String k,String v);Editor putBoolean(String k,boolean v);Editor putStringSet(String k,Set<String> v);void apply();}
}
class ApplicationInfo { String packageName; ApplicationInfo(String s){packageName=s;} String loadLabel(Object pm){return packageName;} }
class PackageManager {
 static class NameNotFoundException extends Exception {}
 ApplicationInfo getApplicationInfo(String s,int flags)throws NameNotFoundException {
  if(s.equals("missing"))throw new NameNotFoundException();return new ApplicationInfo(s);
 }
}
class Prefs implements SharedPreferences,SharedPreferences.Editor {
 final Map<String,String> disk; Prefs(Map<String,String> d){disk=d;}
 public Map<String,?> getAll(){return disk;}
 public String getString(String k,String v){return disk.containsKey(k)?disk.get(k):v;}
 public boolean getBoolean(String k,boolean v){return disk.containsKey(k)?Boolean.parseBoolean(disk.get(k)):v;}
 public Set<String> getStringSet(String k,Set<String> v){if(disk.containsKey(k))throw new AssertionError("set prefs not populated by fixture");return v;}
 public Prefs edit(){return this;} public Prefs putString(String k,String v){disk.put(k,v);return this;} public void apply(){}
 public Prefs putBoolean(String k,boolean v){disk.put(k,String.valueOf(v));return this;}
 public Prefs putStringSet(String k,Set<String> v){throw new AssertionError("set prefs outside fixture");}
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
class Uri{static Object parse(String u){return u;}
 static String encode(String s){throw new AssertionError("folder URI outside fixture");}
 static String decode(String s){throw new AssertionError("folder URI outside fixture");}
}
class Intent {static String ACTION_DELETE="del";Intent(String a,Object b){}}
class Toast {static int LENGTH_SHORT;static Toast makeText(Object a,String s,int i){return new Toast();}void show(){}}
class Entry {int clears;void clear(){clears++;}}
class RV extends View {
 boolean computing; int notices; List<Runnable> queue=new ArrayList<Runnable>(); HomeFavoritesGrid owner;
 boolean isComputingLayout(){return computing;} void post(Runnable r){queue.add(r);} RV getAdapter(){return this;}
 void notifyDataSetChanged(){if(computing)throw new AssertionError("mutation during layout");notices++;}
 void notifyItemMoved(int from,int to){if(computing)throw new AssertionError("mutation during layout");moves++;movePairs.add(from+","+to);}int moves;final List<String> movePairs=new ArrayList<String>();
 void drain(){int n=0;while(!queue.isEmpty()){if(++n>20)throw new AssertionError("queue stuck");queue.remove(0).run();}}
}
class HomeFavoritesGrid{
 List<ApplicationInfo> apps=new ArrayList<ApplicationInfo>(); Entry entry=new Entry(); Object entrySource;
 RV rv=new RV();int submission; IconGrid physics;
 HomeFavoritesGrid(MainActivity a){physics=new IconGrid(a,this);}
 '''+submit+r'''
}
class MainActivity{ static final int DOCK_MAX=16; int dockCols(){return 5;} String uninstallRequested; void requestUninstall(String p){uninstallRequested=p;}
 Icons iconDrag;View iconMenuView;final Icons moveIcons=new Icons(this);Icons icons(){return moveIcons;}
 final List<ApplicationInfo> allApps=new ArrayList<ApplicationInfo>();
 ApplicationInfo getApplicationInfo(){return new ApplicationInfo("launcher");}
 String openFolder;Prefs sp;String cur="home";HomeFavoritesGrid favGrid=new HomeFavoritesGrid(this);int selects;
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
  MainActivity latest=host("old","");HomeFavoritesGrid g=latest.favGrid;visible(latest);g.rv.notices=0;
  g.entrySource=new Object();g.rv.computing=true;
  List<ApplicationInfo> next=new ArrayList<ApplicationInfo>();next.add(new ApplicationInfo("new"));latest.saveFavApps(Arrays.asList("new"));g.submit(next);next.clear();
  ok(keys(g).equals("old")&&g.rv.notices==0,"layout defers data mutation as well as notification");
  ok(g.entrySource==null&&g.entry.clears>0,"pending focus cleared");
  g.rv.computing=false;g.rv.drain();ok(keys(g).equals("new")&&g.rv.notices==1,"immutable snapshot applied");
  g.rv.computing=true;latest.saveFavApps(Arrays.asList("stale"));g.submit(Arrays.asList(new ApplicationInfo("stale")));latest.saveFavApps(Collections.<String>emptyList());g.submit(Collections.<ApplicationInfo>emptyList());
  g.rv.computing=false;g.rv.drain();ok(g.apps.isEmpty()&&g.rv.notices==2,"latest submission wins, last item removal");
  // Both real menu callbacks must dispatch their own exact View to Move mode.
  MainActivity move=host("a", "a");move.iconMenuView=new View();
  move.favMenu(new ApplicationInfo("a"));OsdDialog.choose("Move");
  ok(move.moveIcons.starts==1&&move.moveIcons.last==move.iconMenuView,"Home Move dispatches exact icon");
  move.dockMenu(new ApplicationInfo("a"),0);OsdDialog.choose("Move");
  ok(move.moveIcons.starts==2&&move.moveIcons.last==move.iconMenuView,"dock Move dispatches exact icon");
  ok(move.favApps().equals(Arrays.asList("a"))&&move.sp.getString("dock","").equals("a"),"Move entry alone does not mutate pins");
  // Actual production iconMenu resolves the clicked stable item to its own
  // physical dock slot. Duplicate packages must not collapse both rows.
  for(int target:new int[]{0,5}){
   MainActivity wired=host("stay","same,,other,,,same");
   List<IconLayout.Item> row=wired.icons().layout().row(IconLayout.DOCK);
   View clicked=new View();wired.iconMenu(row.get(target),IconLayout.DOCK,clicked);
   ok(wired.iconMenuView==clicked,"actual dock menu retains exact source View");
   OsdDialog.choose("Remove from dock");
   String[] saved=wired.sp.getString("dock", "").split(",",-1);
   ok(saved[target].equals(""),"actual icon menu removes selected physical dock slot");
   ok(saved[target==0?5:0].equals("same"),"other row duplicate survives actual menu wiring");
   ok(saved[2].equals("other")&&wired.favApps().equals(Arrays.asList("stay")),"actual dock menu leaves neighbors and Home intact");
  }
  // Actual submit dispatch runs actual IconGrid.reload with the actual model.
  // Persist first, as removeHomeFavorite does. A conflicting fresh argument
  // must never overwrite the saved model or pretend to be a live drag draft.
  MainActivity dispatch=host("one","");HomeFavoritesGrid delegated=dispatch.favGrid;
  Physics observed=new Physics(dispatch,delegated);delegated.physics=observed;
  delegated.submit(Arrays.asList(new ApplicationInfo("unpersisted")));
  ok(observed.reloads==1,"physics-backed submit delegates once");
  ok(observed.observed.get(0).equals(Arrays.asList("one")),"real reload publishes persisted model during dispatch");
  ok(keys(delegated).equals("one")&&delegated.rv.notices==1,"real physics owns adapter notification");
  dispatch.saveFavApps(Collections.<String>emptyList());
  delegated.submit(Arrays.asList(new ApplicationInfo("stale-argument")));
  ok(observed.reloads==2&&delegated.apps.isEmpty(),"last item removal delegates with empty persisted model");
  ok(observed.observed.get(1).isEmpty(),"real physics publishes empty saved snapshot at second dispatch");
  ok(delegated.rv.notices==2,"one real adapter notification per structural change");
  // Real draft reorder preserves item IDs. Actual reload must translate icon
  // positions through the optional full-span widget header, not move the header.
  for(boolean withHeader:new boolean[]{false,true}){
   MainActivity reordered=host("one,two","");HomeFavoritesGrid h=reordered.favGrid;
   h.physics=new IconGrid(reordered,h,withHeader?new View():null);visible(reordered);
   reordered.icons().draft=reordered.icons().layout().copy();
   Collections.swap(reordered.icons().draft.row(IconLayout.HOME),0,1);
   h.submit(Collections.<ApplicationInfo>emptyList());
   ok(keys(h).equals("two,one"),"actual reload uses live drag draft order");
   ok(h.rv.notices==1&&h.rv.moves==1,"draft crossing moves one item without rebinding");
   ok(h.rv.movePairs.equals(Arrays.asList(withHeader?"2,1":"1,0")),"real adapterPosition preserves optional widget header");
  }
  System.out.println("Production Home/dock removal and submit checks passed: "+checks);
 }
}
'''+layout_source+'\n'
with tempfile.TemporaryDirectory() as tmp:
    path=Path(tmp)/"HomeRemovalHarness.java";path.write_text(java)
    subprocess.run(["javac","-nowarn","--release","8","-d",tmp,str(path)],check=True,timeout=20)
    subprocess.run(["java","-cp",tmp,"HomeRemovalHarness"],check=True,timeout=15)
# Physics now owns the mounted adapter. Assert the current stable identity
# contract instead of requiring the removed legacy unstable adapter setup.
physics=(src/"IconGrid.java").read_text()
assert "adapter.setHasStableIds(true);rv.setAdapter(adapter);" in physics
assert "String id=visible.get(position-headerCount()).id;Long v=ids.get(id);" in physics
assert "if(position<headerCount())return Long.MIN_VALUE;" in physics
assert "v=(long)ids.size()+1;ids.put(id,v);" in physics
assert "if (physics != null) physics.reload();" in grid
assert "a.cell(apps.get(0)" not in grid
assert "validPosition(pos)" in grid
# Actual iconMenu slot routing is exercised above, not inferred from an obsolete
# MainActivity.dock() source spelling removed when IconDock became the owner.
assert 'performLongClick()' in (src/"RemoteActions.java").read_text()
assert 'KeyEvent.KEYCODE_BUTTON_START' in main and 'f.performLongClick()' in main
print("Static wiring guards passed, not a device input test")
