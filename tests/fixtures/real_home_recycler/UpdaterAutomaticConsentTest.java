package com.android.cts.kitsunebihome;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import static com.android.cts.kitsunebihome.UpdaterAutomaticPolicy.Mode.*;

/** Actual production launcher foreground/setup, not an isolated preference mock. No real network/install. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome",
    qualifiers="w960dp-h540dp-land-mdpi",shadows=StorageManagerShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class UpdaterAutomaticConsentTest {
    Context app;UpdaterStore store;
    ActivityController<MainActivity> lifecycle;MainActivity activity;
    @Before public void before()throws Exception {
        app=RuntimeEnvironment.getApplication();
        ShadowSettings.setCanDrawOverlays(false);
        HomeKeyService.instance=null;HomeKeyService.connected=false;
        delete(app.getNoBackupFilesDir());app.getNoBackupFilesDir().mkdirs();store=new UpdaterStore(app);
        app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true)
            .putBoolean("dataHidden",true).putBoolean("hideDock",true).putString("homeApps","")
            .putBoolean("tabsCustomized",true).putString("tabs","home,apps").commit();
        RebootSchedule.prefs(app).edit().remove(RebootSchedule.ENABLED).commit();
        UpdaterController controller=UpdaterController.get(app);
        Field field=UpdaterController.class.getDeclaredField("worker");field.setAccessible(true);
        ((ExecutorService)field.get(controller)).submit(()->{}).get(10,TimeUnit.SECONDS);
    }
    static void delete(File f){if(f.isDirectory()){File[] fs=f.listFiles();if(fs!=null)for(File c:fs)delete(c);}f.delete();}
    void settle()throws Exception {
        Field field=UpdaterSetup.class.getDeclaredField("IO");field.setAccessible(true);
        ExecutorService worker=(ExecutorService)field.get(null);
        for(int i=0;i<4;i++){
            worker.submit(()->{}).get(10,TimeUnit.SECONDS);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
    }
    void boot()throws Exception {
        lifecycle=Robolectric.buildActivity(MainActivity.class);
        lifecycle.setup().visible();activity=lifecycle.get();settle();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1100,TimeUnit.MILLISECONDS);settle();
    }
    void stop()throws Exception {
        if(lifecycle!=null){lifecycle.pause().stop().destroy();lifecycle=null;}
        if(activity!=null)activity.h.removeCallbacksAndMessages(null);
        settle();
    }
    @After public void after()throws Exception {stop();OsdDialog.dismissAll();}
    AlertDialog dialog(){
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(d);assertTrue(d.isShowing());return d;
    }
    void pick(AlertDialog d,int position){d.getListView().performItemClick(null,position,position);}
    void save(AlertDialog d)throws Exception {d.getButton(DialogInterface.BUTTON_POSITIVE).performClick();settle();}
    @Test public void firstForegroundPromptHasExactTitleFourChoicesAndOffPreselectedWithoutOverlayPermission()throws Exception {
        assertFalse(OsdWindow.available(app));boot();AlertDialog d=dialog();
        assertEquals("Automatic updates",Shadows.shadowOf(d).getTitle().toString());
        assertEquals(4,d.getListView().getAdapter().getCount());
        for(int i=0;i<4;i++)assertEquals(UpdaterAutomaticPolicy.Mode.values()[i].label,d.getListView().getAdapter().getItem(i));
        assertEquals(0,d.getListView().getCheckedItemPosition());
        assertFalse(store.nightlyEnabled());assertFalse(RebootSchedule.prefs(app).getBoolean(RebootSchedule.ENABLED,false));
    }
    @Test public void changingHighlightWithoutSaveCannotEnableAndCancelIsAcknowledgedOnce()throws Exception {
        boot();AlertDialog d=dialog();pick(d,ANY_NETWORK.ordinal());assertFalse(store.nightlyEnabled());
        d.cancel();settle();UpdaterStore.State state=new UpdaterStore(app).read();
        assertTrue(state.automaticUpdatesAcknowledged);assertEquals(OFF,state.automaticUpdateMode);
        assertFalse(state.nightlyEnabled);stop();boot();assertFalse(d.isShowing());
        assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());
    }
    @Test public void saveOffIsDurableAndDoesNotRepeatAfterRestart()throws Exception {
        boot();AlertDialog d=dialog();save(d);assertTrue(store.read().automaticUpdatesAcknowledged);
        assertEquals(OFF,new UpdaterStore(app).read().automaticUpdateMode);stop();boot();
        assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());assertFalse(store.nightlyEnabled());
    }
    @Test public void explicitNonOffSaveIsOnlyEnablePathAndRestartsPreserveChosenScope()throws Exception {
        boot();AlertDialog d=dialog();pick(d,LIMITED_CELL.ordinal());assertFalse(store.nightlyEnabled());
        save(d);UpdaterStore.State state=new UpdaterStore(app).read();
        assertTrue(state.automaticUpdatesAcknowledged);assertTrue(state.nightlyEnabled);
        assertEquals(LIMITED_CELL,state.automaticUpdateMode);
        stop();boot();assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        assertEquals(LIMITED_CELL,store.read().automaticUpdateMode);
    }
    @Test public void leavingForegroundDismissesPromptOffAndDoesNotPromptInBackground()throws Exception {
        boot();AlertDialog d=dialog();pick(d,WIFI_ONLY.ordinal());lifecycle.pause();settle();
        assertFalse(d.isShowing());assertEquals(OFF,new UpdaterStore(app).read().automaticUpdateMode);
        assertTrue(store.read().automaticUpdatesAcknowledged);
        lifecycle.resume();settle();assertFalse(d.isShowing());
    }
    @Test public void legacyUpgradeWithoutAcknowledgementPromptsOffEvenIfOldBooleanWasTrue()throws Exception {
        store.setBackend("app");File f=new File(app.getNoBackupFilesDir(),"updater-store.json");
        JSONObject j=new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()),"UTF-8"));
        j.remove("automaticUpdatesAcknowledged");j.remove("automaticUpdateMode");j.put("nightly",true);
        java.nio.file.Files.write(f.toPath(),j.toString().getBytes("UTF-8"));
        boot();AlertDialog d=dialog();assertEquals(0,d.getListView().getCheckedItemPosition());
        assertFalse(store.nightlyEnabled());d.dismiss();settle();assertEquals(OFF,store.read().automaticUpdateMode);
    }
    @Test public void alreadyAcknowledgedExplicitOptInIsKeptAndDoesNotPrompt()throws Exception {
        store.setAutomaticMode(WIFI_ONLY);boot();
        AlertDialog d=ShadowAlertDialog.getLatestAlertDialog();assertTrue(d==null||!d.isShowing());
        assertEquals(WIFI_ONLY,new UpdaterStore(app).read().automaticUpdateMode);assertTrue(store.nightlyEnabled());
    }
    static class Controller implements UpdaterSettings.Controller {
        UpdaterAutomaticPolicy.Mode mode=OFF;int writes,manual;
        public UpdaterSettings.Snapshot snapshot(){return new UpdaterSettings.Snapshot(Collections.emptyList(),"Ready",false,mode,"app","");}
        public void update(String pkg){manual++;}
        public void updateAll(){manual++;}
        public void add(UpdaterSettings.SourceDraft d){}
        public void setBackend(String b){}
        public void setNightly(boolean v){throw new AssertionError("Boolean UI bypass");}
        public void setAutomaticMode(UpdaterAutomaticPolicy.Mode m){mode=m;writes++;}
        public void approve(String pkg){}
    }
    View find(View v,String value) {
        if(v instanceof TextView&&((TextView)v).getText().toString().endsWith(value))return v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){View f=find(g.getChildAt(i),value);if(f!=null)return f;}}
        return null;
    }
    @Test public void controlPanelUsesSameFourModesExplicitSaveAndManualActionStaysAvailable() {
        ShadowSettings.setCanDrawOverlays(true);Controller controller=new Controller();
        UpdaterSettings.Page page=new UpdaterSettings.Page(app,controller);page.show();page.refresh();
        page.updateAll.performClick();assertEquals(1,controller.manual);assertEquals(0,controller.writes);
        page.nightly.performClick();OsdDialog chooser=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
        assertTrue(chooser.selectedRow instanceof TextView);
        assertTrue(((TextView)chooser.selectedRow).getText().toString().endsWith("Off"));
        for(UpdaterAutomaticPolicy.Mode m:UpdaterAutomaticPolicy.Mode.values())assertNotNull(find(chooser.getWindow().getDecorView(),m.label));
        find(chooser.getWindow().getDecorView(),"Over any network").performClick();
        assertEquals(OFF,controller.mode);chooser.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        assertEquals(ANY_NETWORK,controller.mode);assertEquals(1,controller.writes);
        page.refresh();page.nightly.performClick();chooser=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
        assertTrue(((TextView)chooser.selectedRow).getText().toString().endsWith("Over any network"));
        find(chooser.getWindow().getDecorView(),"Off").performClick();
        chooser.back();assertEquals(ANY_NETWORK,controller.mode);assertEquals(1,controller.writes);
        page.updateAll.performClick();assertEquals(2,controller.manual);
    }
}
