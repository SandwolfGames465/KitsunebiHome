package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import android.net.Uri;
import java.util.*;

/** A drag edits a private snapshot. Only a validated drop publishes, in one preferences editor.
 * Legacy keys stay authoritative so existing menus and hidden/uninstalled pins are not lost. */
final class IconLayout {
  static final String HOME = "home", DOCK = "dock", APPS = "apps";
  static final String PREFIX = "~folder~";
  static String folderKey(String name) { return PREFIX + Uri.encode(name); }
  static boolean folder(String key) { return key != null && key.startsWith(PREFIX); }
  static String name(String key) { return Uri.decode(key.substring(PREFIX.length())); }
  static final class Item {
    final String id, key;
    Item(String id, String key) { this.id=id; this.key=key; }
  }
  static final class State {
    final Map<String,List<Item>> rows = new LinkedHashMap<String,List<Item>>();
    final Set<String> names = new TreeSet<String>(), local = new HashSet<String>();
    boolean custom;
    long next;
    List<Item> row(String id) {
      List<Item> r=rows.get(id); if(r==null){r=new ArrayList<Item>();rows.put(id,r);}return r;
    }
    Item make(String key){return new Item("new"+(++next),key);}
    State copy() {
      State c=new State();c.custom=custom;c.next=next;c.names.addAll(names);c.local.addAll(local);
      for(Map.Entry<String,List<Item>> e:rows.entrySet())c.rows.put(e.getKey(),new ArrayList<Item>(e.getValue()));
      return c;
    }
    int index(String container,String id){List<Item> r=row(container);for(int i=0;i<r.size();i++)if(r.get(i)!=null&&r.get(i).id.equals(id))return i;return -1;}
    Item find(String id){for(List<Item> r:rows.values())for(Item i:r)if(i!=null&&i.id.equals(id))return i;return null;}
    String container(String id){for(String s:rows.keySet())if(index(s,id)>=0)return s;return null;}
  }
  static List<String> split(String text,boolean blanks) {
    List<String> l=new ArrayList<String>();for(String s:text.split(",",-1))if(blanks||!s.isEmpty())l.add(s);return l;
  }
  static List<Item> items(String container,List<String> keys){List<Item> r=new ArrayList<Item>();for(int i=0;i<keys.size();i++){String k=keys.get(i);r.add(k.isEmpty()?null:new Item(container+"#"+i+"#"+k,k));}return r;}
  static String join(List<Item> row) {StringBuilder b=new StringBuilder();for(int i=0;i<row.size();i++){if(i>0)b.append(',');if(row.get(i)!=null)b.append(row.get(i).key);}return b.toString();}
  static String signature(SharedPreferences p){
    TreeMap<String,String> m=new TreeMap<String,String>();
    for(Map.Entry<String,?> e:p.getAll().entrySet()) {
      String k=e.getKey();
      if(k.equals("homeApps")||k.equals("dock")||k.equals("folders")||k.equals("pinnedFolders")||k.startsWith("f_")||k.startsWith("icon")||k.startsWith("ov_")||k.toLowerCase(java.util.Locale.ROOT).contains("hidden")||k.equals("hideGamesFromApps")){
        Object v=e.getValue();
        m.put(k,v instanceof Set ? new TreeSet<String>((Set<String>)v).toString():String.valueOf(v));
      }
    }
    return m.toString();
  }
  static State read(SharedPreferences p,List<String> catalog) {
    State s=new State();
    s.custom=p.getBoolean("iconCustomApps",false);
    s.names.addAll(p.getStringSet("folders",Collections.<String>emptySet()));
    s.local.addAll(p.getStringSet("iconLocalFolders",Collections.<String>emptySet()));
    List<String> home=split(p.getString("homeApps",""),false);
    // Older builds wrote pinnedFolders but never rendered them. Keep all those pins.
    for(String n:new TreeSet<String>(p.getStringSet("pinnedFolders",Collections.<String>emptySet())))
      if(s.names.contains(n)&&!home.contains(folderKey(n)))home.add(folderKey(n));
    s.rows.put(HOME,items(HOME,home));
    List<String> dock=split(p.getString("dock",""),true);while(dock.size()<16)dock.add("");
    s.rows.put(DOCK,items(DOCK,dock.subList(0,16)));
    Set<String> members=new HashSet<String>();
    for(String n:s.names){
      List<String> keys=split(p.getString("f_"+n,""),false);
      s.rows.put(folderKey(n),items(folderKey(n),keys));
      if(!s.local.contains(n))members.addAll(keys);
    }
    List<String> roots=new ArrayList<String>();
    for(String n:s.names)if(!s.local.contains(n))roots.add(folderKey(n));
    for(String k:catalog)if(!members.contains(k)&&!roots.contains(k))roots.add(k);
    // Save-order-only packages remain in raw order even while unavailable/hidden/in folders.
    List<String> order=split(p.getString("iconAppsOrder",""),false);
    for(String k:roots)if(!order.contains(k))order.add(k);
    s.rows.put(APPS,items(APPS,s.custom?order:roots));
    return s;
  }
  static boolean validSource(State s,String container,String id){int i=s.index(container,id);return i>=0&&s.row(container).get(i)!=null;}
  static void remove(State s,String container,String id){
    int n=s.index(container,id);if(n<0)return;
    if(DOCK.equals(container))s.row(container).set(n,null);else s.row(container).remove(n);
  }
  /** Catalog drags copy into pins. Existing Home/dock placements move. No item is silently evicted. */
  static boolean move(State s,String source,String id,String target,int index,int visibleDock) {
    if(!validSource(s,source,id))return false;
    Item item=s.row(source).get(s.index(source,id));
    if(APPS.equals(target)&&!s.custom)return false;
    if(folder(target)&&folder(item.key))return false;
    List<Item> dest=s.row(target);int src=s.index(source,id);
    if(DOCK.equals(target)){
      if(index<0||index>=Math.min(16,visibleDock))return false;
      if(source.equals(target)){Item displaced=dest.get(index);dest.set(index,item);dest.set(src,displaced);return true;}
      if(dest.get(index)!=null)return false;
    }
    if(folder(target)&&!source.equals(target)){
      for(Item i:dest)if(i!=null&&i.key.equals(item.key))return false;
    }
    if(APPS.equals(target)&&!source.equals(target)){
      // Returning a pin to the catalog doesn't remove its installed catalog entry.
      remove(s,source,id);
      Item existing=null;
      for(Item i:dest)if(i!=null&&i.key.equals(item.key)){existing=i;break;}
      if(folder(item.key))s.local.remove(name(item.key));
      if(existing!=null)dest.remove(existing);else existing=s.make(item.key);
      dest.add(Math.max(0,Math.min(index,dest.size())),existing);
      return true;
    }
    Item placed=item;
    if(APPS.equals(source)&&!APPS.equals(target))placed=s.make(item.key);
    else remove(s,source,id);
    if(DOCK.equals(target))dest.set(index,placed);
    else {
      if(source.equals(target)&&src<index)index--;
      dest.add(Math.max(0,Math.min(index,dest.size())),placed);
    }
    return true;
  }
  /** Pulls a member out of an open folder. Membership ends, other members and the raw Apps order are kept,
   * and an emptied folder is retained exactly as other removal paths retain it. */
  static boolean eject(State s,String container,String id){
    if(!folder(container)||!validSource(s,container,id))return false;
    Item item=s.row(container).get(s.index(container,id));
    if(folder(item.key))return false;
    remove(s,container,id);
    if(s.custom&&!s.local.contains(name(container))){
      // An app already listed in the raw custom order keeps its position; only a missing one is appended.
      List<Item> apps=s.row(APPS);boolean listed=false;
      for(Item i:apps)if(i!=null&&i.key.equals(item.key)){listed=true;break;}
      if(!listed)apps.add(s.make(item.key));
    }
    return true;
  }
  /** Folder hover is a separate transaction, never implied merely by crossing another icon. */
  static boolean group(State s,String source,String id,String target,String targetId) {
    if(!validSource(s,source,id)||id.equals(targetId))return false;
    Item a=s.find(id),b=s.find(targetId);
    if(a==null||b==null||folder(a.key)||a.key.equals(b.key))return false;
    if(folder(b.key)){
      List<Item> members=s.row(b.key);for(Item i:members)if(i.key.equals(a.key))return false;
      if(!APPS.equals(source))remove(s,source,id);
      members.add(s.make(a.key));
      if(!s.local.contains(name(b.key)))removeMembership(s,a.key,b.key);
      return true;
    }
    if(!validSource(s,target,targetId))return false;
    String n="Folder";int suffix=2;while(s.names.contains(n))n="Folder "+suffix++;
    String key=folderKey(n);s.names.add(n);
    // Grouping Home/dock pins must not unexpectedly hide those apps in the Apps catalog.
    if(!APPS.equals(target))s.local.add(n);
    List<Item> members=s.row(key);members.add(s.make(b.key));members.add(s.make(a.key));
    if(!APPS.equals(source)||APPS.equals(target))remove(s,source,id);
    int pos=s.index(target,targetId);
    if(pos<0)return false;
    s.row(target).set(pos,s.make(key));
    if(APPS.equals(target)){removeMembership(s,a.key,key);removeMembership(s,b.key,key);}
    return true;
  }
  static void removeMembership(State s,String pkg,String except) {
    for(String n:s.names){String key=folderKey(n);if(key.equals(except)||s.local.contains(n))continue;
      Iterator<Item> it=s.row(key).iterator();while(it.hasNext())if(pkg.equals(it.next().key))it.remove();
    }
  }
  static boolean commit(SharedPreferences p,String expected,State s){
    if(!signature(p).equals(expected))return false;
    SharedPreferences.Editor e=p.edit().putString("homeApps",join(s.row(HOME))).putString("dock",join(s.row(DOCK)))
      .putBoolean("iconCustomApps",s.custom).putString("iconAppsOrder",join(s.row(APPS)))
      .putStringSet("folders",new HashSet<String>(s.names)).putStringSet("iconLocalFolders",new HashSet<String>(s.local));
    Set<String> pins=new HashSet<String>();
    for(Item i:s.row(HOME))if(i!=null&&folder(i.key))pins.add(name(i.key));
    e.putStringSet("pinnedFolders",pins);
    for(String n:s.names)e.putString("f_"+n,join(s.row(folderKey(n))));
    e.apply();return true;
  }
}
