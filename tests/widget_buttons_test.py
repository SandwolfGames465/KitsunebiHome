from pathlib import Path
import subprocess,tempfile,shutil
repo=Path(__file__).resolve().parents[1];src=repo/'src/com/android/cts/kitsunebihome'
with tempfile.TemporaryDirectory() as d:
    p=Path(d)
    (p/'Context.java').write_text('''package android.content;
public class Context {
 public SharedPreferences prefs=new SharedPreferences();
 public SharedPreferences getSharedPreferences(String k,int m){return prefs;}
}''')
    (p/'SharedPreferences.java').write_text('''package android.content;
public class SharedPreferences {
 public java.util.Map<String,Boolean> values=new java.util.HashMap<String,Boolean>();
 public boolean getBoolean(String k,boolean v){return values.containsKey(k)?values.get(k):v;}
}''')
    shutil.copy(src/'WidgetButtons.java',p/'WidgetButtons.java')
    (p/'WidgetButtonsTest.java').write_text('''package com.android.cts.kitsunebihome;
import android.content.Context;import java.util.*;
class WidgetButtonsTest {
 static int checks;static void ok(boolean b){checks++;if(!b)throw new AssertionError(checks);}
 public static void main(String[]args){
  Context c=new Context();List<String> tabs=Arrays.asList("home","apps","widgets","w:41","w:62");
  LinkedHashMap<String,String> locations=WidgetButtons.locations(tabs);
  ok(locations.size()==4);
  ok(new ArrayList<String>(locations.keySet()).equals(Arrays.asList("home","widgets","w:41","w:62")));
  for(String key:locations.keySet())ok(WidgetButtons.shown(c,key));
  c.prefs.values.put(WidgetButtons.key("w:41"),true);
  ok(!WidgetButtons.shown(c,"w:41"));ok(WidgetButtons.shown(c,"w:62"));
  c.prefs.values.put(WidgetButtons.key("home"),true);
  ok(!WidgetButtons.shown(c,"home"));ok(WidgetButtons.shown(c,"widgets"));
  List<String> reordered=Arrays.asList("w:62","home","w:41");
  ok(!WidgetButtons.shown(c,new ArrayList<String>(WidgetButtons.locations(reordered).keySet()).get(3)));
  c.prefs.values.put(WidgetButtons.key("w:41"),false);ok(WidgetButtons.shown(c,"w:41"));
  ok(WidgetButtons.locations(Collections.<String>emptyList()).size()==2);
  System.out.println(checks+" per-location widget-button default/isolation/reorder checks passed");
 }
}''')
    subprocess.run(['javac','--release','8','-d',d,*map(str,p.glob('*.java'))],check=True)
    subprocess.run(['java','-cp',d,'com.android.cts.kitsunebihome.WidgetButtonsTest'],check=True)
controls=(src/'LauncherControls.java').read_text()
assert 'if (ts.widgetsOk)' in controls and 'WidgetButtons.locations(ts.tabs).entrySet()' in controls
assert '"Hide + Add widget on "' in controls and 'WidgetButtons.key(location.getKey())' in controls
print('General Settings builds separate per-page hide switches on widget-capable devices')
