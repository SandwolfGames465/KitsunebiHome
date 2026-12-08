package com.android.cts.kitsunebihome;
import android.app.*;import android.content.*;import android.content.pm.*;import android.text.TextUtils;import android.view.*;import android.widget.*;import java.util.*;import org.json.JSONObject;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
/** Actual compact-strip rendering and package labels; no action/persistence migration. */
@RunWith(RobolectricTestRunner.class) @Config(sdk={21,24,28},manifest=Config.NONE,qualifiers="w240dp-h320dp-mdpi") @LooperMode(LooperMode.Mode.PAUSED)
public class CompactStripLabelRobolectricTest {
 public static class CompactActivity extends MainActivity {@Override boolean compact(){return true;}@Override void immersiveHint(boolean shown){}}
 CompactActivity a;
 @Before public void init(){a=Robolectric.buildActivity(CompactActivity.class).get();a.sp=a.getSharedPreferences("k",0);a.sp.edit().clear().commit();a.hint=new LinearLayout(a);}
 @After public void close(){if(a!=null)a.finish();}
 void install(String p,String name){
  ApplicationInfo ai=new ApplicationInfo();ai.packageName=p;ai.enabled=true;ai.nonLocalizedLabel=name;
  ActivityInfo act=new ActivityInfo();act.packageName=p;act.name=p+".Main";act.applicationInfo=ai;act.nonLocalizedLabel="A deliberately long activity label unrelated to the application's short name";act.exported=true;act.enabled=true;
  PackageInfo pi=new PackageInfo();pi.packageName=p;pi.applicationInfo=ai;pi.activities=new ActivityInfo[]{act};Shadows.shadowOf(a.getPackageManager()).installPackage(pi);
  ResolveInfo ri=new ResolveInfo();ri.activityInfo=act;Shadows.shadowOf(a.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(p),ri);
 }
 TextView key(int n){return(TextView)a.hint.getChildAt(n);}
 void assertApp(String p,String name){
  install(p,name);CompactTarget.set(a,"app:"+p);Map<String,?> before=new HashMap<>(a.sp.getAll());Intent intent=RemoteAppActions.launchIntent(a,CompactTarget.read(a));assertNotNull(intent);
  a.updateHint();assertEquals(name,key(0).getText().toString());assertEquals("Open "+name+" ("+p+")",CompactTarget.label(a));assertEquals("Left softkey: Open "+name+" ("+p+")","Left softkey: "+CompactTarget.label(a));
  assertEquals("app:"+p,CompactTarget.read(a));assertEquals(before,a.sp.getAll());assertEquals(intent.toUri(0),RemoteAppActions.launchIntent(a,CompactTarget.read(a)).toUri(0));assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  assertEquals("OK",key(1).getText().toString());assertEquals("Settings",key(2).getText().toString());for(int n=0;n<3;n++){assertEquals(14f,key(n).getTextSize(),0f);assertEquals(TextUtils.TruncateAt.END,key(n).getEllipsize());assertFalse(key(n).isFocusable());assertEquals(3,key(n).getPaddingLeft());assertEquals(0,key(n).getPaddingBottom());}
 }
 @Test public void notificationsAppNameOnlyPreservesVerboseSettingsAndSavedAction(){assertApp("notifications.android.com.ntnotification","Notifications");}
 @Test public void contactBookIsNotSpecialCased(){assertApp("fixture.contactbook","ContactBook");}
 @Test @Config(sdk=28) @GraphicsMode(GraphicsMode.Mode.NATIVE) public void longUnicodeNameRemainsAppNameAndEllipsizesInsideItsCell(){
  String name="連絡先と通知 📚 Καλημέρα Привет Welt ";assertApp("fixture.unicode",name+name+name);a.hint.measure(View.MeasureSpec.makeMeasureSpec(240,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(320,View.MeasureSpec.AT_MOST));a.hint.layout(0,0,240,a.hint.getMeasuredHeight());assertEquals(key(0).getWidth(),key(2).getWidth());assertEquals(40,key(1).getWidth());assertEquals(1,key(0).getLineCount());assertTrue(key(0).getLayout().getEllipsisCount(0)>0);
 }
 @Test public void builtinLabelAndSelectionStayUnchanged(){CompactTarget.set(a,"tab:notifications");Map<String,?> before=new HashMap<>(a.sp.getAll());a.updateHint();assertEquals("Notifications",key(0).getText().toString());assertEquals(CompactTarget.label(a),CompactTarget.stripLabel(a));assertEquals(before,a.sp.getAll());}
 @Test public void missingAppFallsBackToPackageWithoutRewritingAssignment(){CompactTarget.set(a,"app:fixture.missing");Map<String,?> before=new HashMap<>(a.sp.getAll());a.updateHint();assertEquals("fixture.missing",key(0).getText().toString());assertEquals("Open fixture.missing (unavailable)",CompactTarget.label(a));assertEquals(before,a.sp.getAll());}
 @Test public void appWhoseActualNameBeginsOpenKeepsItsOwnName(){assertApp("fixture.openbook","Open Book");}
 @Test public void explicitShortcutNameIsSeparateAndNotReformatted()throws Exception{JSONObject row=new JSONObject().put("label","My chosen shortcut title");assertEquals("My chosen shortcut title",HomeShortcuts.label(row));assertNull(RemoteAppActions.packageName(HomeShortcuts.PREFIX+"fixture"));}
}
