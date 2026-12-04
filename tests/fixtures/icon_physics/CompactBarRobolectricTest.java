package com.android.cts.kitsunebihome;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;

/** Exercise real activity dispatch and bar routing, not only the key pairing helper. */
public class CompactBarRobolectricTest extends CompactLayoutRobolectricTest {
  KeyEvent key(long t,int action,int code){return new KeyEvent(t,t+10,action,code,0,0,1,4);}
  void press(long t,int code){a.dispatchKeyEvent(key(t,0,code));a.dispatchKeyEvent(key(t,1,code));}
  @Test public void barShowsDefaultLeftCenterAndSettings(){
    a.updateHint();
    assertEquals(3,a.hint.getChildCount());
    assertEquals("Notifications",((TextView)a.hint.getChildAt(0)).getText().toString());
    assertEquals("OK",((TextView)a.hint.getChildAt(1)).getText().toString());
    assertEquals("Settings",((TextView)a.hint.getChildAt(2)).getText().toString());
    assertFalse(a.hint.getChildAt(1).isClickable());
  }
  @Test public void physicalLeftOpensPersistedTabWithoutChangingSavedTabOrder(){
    String tabs=a.sp.getString("tabs",null);
    CompactTarget.set(a,"tab:files");
    press(110,KeyEvent.KEYCODE_SOFT_LEFT);
    assertEquals("files",a.cur);
    assertEquals(tabs,a.sp.getString("tabs",null));
    a.select("home");CompactTarget.run(a);assertEquals("files",a.cur);
  }
  @Test public void physicalRightOpensControlPanelOnlyOnRelease(){
    assertFalse(GlobalOsd.visible());
    a.dispatchKeyEvent(key(120,0,KeyEvent.KEYCODE_SOFT_RIGHT));
    assertFalse(GlobalOsd.visible());
    a.dispatchKeyEvent(key(120,1,KeyEvent.KEYCODE_SOFT_RIGHT));
    assertTrue(GlobalOsd.visible());GlobalOsd.dismiss();
  }
  @Test public void pauseDiscardsPendingLeftAndMissingAppKeepsCurrentPage(){
    CompactTarget.set(a,"tab:files");
    a.dispatchKeyEvent(key(130,0,KeyEvent.KEYCODE_SOFT_LEFT));
    controller.pause();controller.resume();
    a.dispatchKeyEvent(key(130,1,KeyEvent.KEYCODE_SOFT_LEFT));assertEquals("home",a.cur);
    CompactTarget.set(a,"app:com.example.notinstalled");
    press(140,KeyEvent.KEYCODE_SOFT_LEFT);assertEquals("home",a.cur);
  }
  @Test public void assignmentPickerStoresSelectedTabAndBarReflectsIt(){
    CompactTarget.pick(a);assertFalse(OsdDialog.OPEN.isEmpty());
    OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
    View row=find(d.body,"Files");assertNotNull(row);row.performClick();
    assertEquals("tab:files",CompactTarget.read(a));a.updateHint();
    assertEquals("Files",((TextView)a.hint.getChildAt(0)).getText().toString());
  }
  View find(View v,String text){
    if(v instanceof TextView && text.contentEquals(((TextView)v).getText()))return v;
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
      View r=find(((ViewGroup)v).getChildAt(i),text);if(r!=null)return r;
    }
    return null;
  }
  @Test public void appPickerPersistsAndPhysicalLeftRevalidatesRemoval(){
    String pkg="compact.picker.example";
    android.content.pm.ApplicationInfo ai=new android.content.pm.ApplicationInfo();
    ai.packageName=pkg;ai.nonLocalizedLabel="Picker test app";ai.enabled=true;
    android.content.pm.PackageInfo pi=new android.content.pm.PackageInfo();pi.packageName=pkg;pi.applicationInfo=ai;
    org.robolectric.shadows.ShadowPackageManager pm=org.robolectric.Shadows.shadowOf(a.getPackageManager());pm.installPackage(pi);
    android.content.pm.ResolveInfo ri=new android.content.pm.ResolveInfo();ri.activityInfo=new android.content.pm.ActivityInfo();
    ri.activityInfo.name="Main";ri.activityInfo.packageName=pkg;ri.activityInfo.applicationInfo=ai;ri.activityInfo.enabled=true;ri.activityInfo.exported=true;
    pm.addResolveInfoForIntent(new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER).setPackage(pkg),ri);
    CompactTarget.pick(a);OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
    View row=find(d.body,"Picker test app ("+pkg+")");assertNotNull(row);row.performClick();
    assertEquals("app:"+pkg,CompactTarget.read(a));
    while(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity()!=null){}
    press(160,KeyEvent.KEYCODE_SOFT_LEFT);
    android.content.Intent launched=org.robolectric.Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(launched);
    assertEquals(pkg,launched.getComponent().getPackageName());
    pm.removePackage(pkg);
    press(170,KeyEvent.KEYCODE_SOFT_LEFT);
    assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
    assertEquals("app:"+pkg,CompactTarget.read(a));
  }
  @Test public void defaultPhysicalLeftActuallyOpensNotifications(){
    assertEquals(CompactTarget.DEFAULT,CompactTarget.read(a));
    press(150,KeyEvent.KEYCODE_SOFT_LEFT);assertEquals("notifications",a.cur);
  }
  @Test public void compactHasNoHamburgerEvenWhenSearchExplicitlyShown(){
    a.sp.edit().putBoolean(MainActivity.HIDE_SEARCH_KEY,false).commit();a.build();
    assertNull(description(a.root,"Launcher menu"));
    assertFalse(a.sp.getBoolean(MainActivity.HIDE_SEARCH_KEY,true));
  }
  View description(View v,String text){
    if(text.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
      View r=description(((ViewGroup)v).getChildAt(i),text);if(r!=null)return r;
    }
    return null;
  }
  @Test public void actualHomeViewportHasNineVisibleCellsAndNoDockResidue(){
    IconGrid grid=a.page.favGrid.physics;
    grid.visible.clear();
    for(int i=0;i<9;i++)grid.visible.add(new IconLayout.Item("test"+i,a.getPackageName()));
    grid.adapter.notifyDataSetChanged();
    View ui=a.shell==null?a.root:a.shell;
    int width=a.land?320:240,height=a.land?240:320;
    ui.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));ui.layout(0,0,width,height);
    androidx.recyclerview.widget.RecyclerView rv=grid.rv;
    assertTrue(rv.getHeight()>0);assertEquals(3,grid.lm.getSpanCount());
    for(int i=0;i<9;i++){
      View cell=grid.lm.findViewByPosition(grid.adapterPosition(i));assertNotNull("cell "+i,cell);
      assertTrue(cell.getTop()>=rv.getPaddingTop());assertTrue(cell.getBottom()<=rv.getHeight()-rv.getPaddingBottom());
    }
    assertNull(a.page.dock);assertNull(a.page.dockBox);
    if(a.dockHost!=null)assertEquals(View.GONE,a.dockHost.getVisibility());
    assertFalse(a.sp.getBoolean("hideDock",true));
  }
  @After public void closePanel(){GlobalOsd.dismiss();}
}
