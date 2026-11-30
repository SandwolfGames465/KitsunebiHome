package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class UpdaterSettingsTest {
    static final String PIN="0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    static final String PIN2="abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
    Application app;
    Fake controller;
    static class Fake implements UpdaterSettings.Controller {
        List<UpdaterSettings.AppRow> rows=new ArrayList<>();
        boolean busy,nightly,fail;
        UpdaterAutomaticPolicy.Mode mode=UpdaterAutomaticPolicy.Mode.OFF;
        int updates,all,adds,approvals,nightlyWrites,backendWrites;
        String backend="app";
        UpdaterSettings.SourceDraft added;
        public UpdaterSettings.Snapshot snapshot(){
            if(fail)throw new IllegalStateException();
            return new UpdaterSettings.Snapshot(rows,busy?"Unknown install outcome":"Ready",busy,mode,backend,"Permission not checked");
        }
        public void update(String p){updates++;}
        public void updateAll(){all++;}
        public void add(UpdaterSettings.SourceDraft s){adds++;added=s;}
        public void setBackend(String b){backend=b;backendWrites++;}
        public void setNightly(boolean b){setAutomaticMode(b?UpdaterAutomaticPolicy.Mode.WIFI_ONLY:UpdaterAutomaticPolicy.Mode.OFF);}
        public void setAutomaticMode(UpdaterAutomaticPolicy.Mode m){mode=m;nightly=m!=UpdaterAutomaticPolicy.Mode.OFF;nightlyWrites++;}
        public void approve(String p){approvals++;}
    }
    @Before public void before(){
        app=RuntimeEnvironment.getApplication();controller=new Fake();
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    }
    @After public void after(){OsdDialog.dismissAll();}
    UpdaterSettings.SourceDraft draft(String type,String location,String pin,String repo,boolean confirm){
        return new UpdaterSettings.SourceDraft("org.example.app",type,location,"",repo,confirm);
    }
    void invalid(Runnable r){try{r.run();fail("Accepted invalid source");}catch(IllegalArgumentException expected){}}
    UpdaterSettings.AppRow row(boolean play){return new UpdaterSettings.AppRow("org.example.app","Example","GitHub","Pending approval",PIN,play,true);}
    @Test public void githubAndDirectNeedNoManualApkPinOrApproval(){
        assertEquals("",draft("github","owner/repo","","",false).repositoryFingerprint);
        assertEquals("",draft("direct","https://example.org/a.apk","","",false).repositoryFingerprint);
    }
    @Test public void fingerprintNormalizesAndDisplaysAllBytes(){
        assertEquals(PIN,UpdaterSettings.fingerprint(UpdaterSettings.displayFingerprint(PIN)));
        assertTrue(UpdaterSettings.displayFingerprint(PIN).startsWith("01 23 45 67"));
        invalid(()->UpdaterSettings.fingerprint("aabb"));
    }
    @Test public void fdroidNeedsSeparateRepositoryPin(){
        invalid(()->draft("fdroid","https://example.org/repo",PIN,"",true));
        invalid(()->draft("fdroid","https://example.org/repo","",PIN2,false));
        assertEquals(PIN2,draft("fdroid","https://example.org/repo","",PIN2,true).repositoryFingerprint);
    }
    @Test public void urlsRejectCleartextCredentialsFragmentsAndMissingHosts(){
        for(final String url:new String[]{"http://example.org/a.apk","https://u:p@example.org/a.apk","https://example.org/a.apk#x","https:///a.apk"})
            invalid(()->draft("direct",url,PIN,"",true));
        assertEquals("https://example.org/a.apk",draft("direct","https://example.org/a.apk",PIN,"",true).location);
    }
    @Test public void githubRequiresOwnerRepoNotArbitraryUrl(){
        invalid(()->draft("github","https://github.com/owner/repo",PIN,"",true));
        invalid(()->draft("github","owner/repo/extra",PIN,"",true));
        assertEquals("owner/repo",draft("github","owner/repo",PIN,"",true).location);
    }
    @Test public void packageAndSourceTypeValidated(){
        invalid(()->new UpdaterSettings.SourceDraft("org.example;sh","github","owner/repo","","",true));
        invalid(()->draft("unknown","owner/repo",PIN,"",true));
    }
    @Test public void playAlwaysSkippedEvenIfStatusSaysApproval(){
        assertEquals("Skipped, managed by Google Play",UpdaterSettings.appStatus(row(true)));
        assertFalse(UpdaterSettings.canUpdate(controller.snapshot(),row(true)));
    }
    @Test public void busyBlocksUpdatesWithoutClearingOrDispatch(){
        controller.busy=true;
        UpdaterSettings.Page page=new UpdaterSettings.Page(app,controller);page.refresh();
        assertFalse(page.updateAll.isEnabled());assertFalse(page.add.isEnabled());assertFalse(page.backend.isEnabled());
        assertTrue(page.state.getText().toString().contains("no force-clear"));
        page.updateAll.performClick();assertEquals(0,controller.all);
        assertFalse(UpdaterSettings.canUpdate(controller.snapshot(),row(false)));
    }
    @Test public void initialPageIsReadOnlyNightlyOffAndEmptyStateVisible(){
        UpdaterSettings.Page page=new UpdaterSettings.Page(app,controller);page.refresh();
        assertEquals(0,controller.adds+controller.updates+controller.all+controller.backendWrites+controller.nightlyWrites);
        assertTrue(page.nightly.getText().toString().contains("Off"));
        assertTrue(((TextView)page.apps.getChildAt(0)).getText().toString().contains("No tracked apps"));
    }
    @Test public void rowStatusRefreshKeepsSameFocusableView(){
        controller.rows.add(row(false));
        UpdaterSettings.Page page=new UpdaterSettings.Page(app,controller);page.refresh();
        View original=page.apps.getChildAt(0);assertTrue(original.isFocusable());
        controller.rows.set(0,new UpdaterSettings.AppRow("org.example.app","Example","GitHub","Downloading",PIN,false,false));
        page.refresh();assertSame(original,page.apps.getChildAt(0));
        assertTrue(((TextView)original).getText().toString().contains("Downloading"));
    }
    @Test public void explicitNightlyAndUpdateAllOnlyDispatchWhenClicked(){
        UpdaterSettings.Page page=new UpdaterSettings.Page(app,controller);page.refresh();
        page.nightly.performClick();assertFalse(controller.nightly);assertEquals(0,controller.nightlyWrites);
        OsdDialog dialog=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
        dialog.body.getChildAt(2).performClick();assertFalse(controller.nightly);
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        assertTrue(controller.nightly);assertEquals(1,controller.nightlyWrites);
        page.updateAll.performClick();assertEquals(1,controller.all);assertEquals(0,controller.updates);
    }
    @Test public void stateReadFailureDisablesMutationsAndCanRecover(){
        UpdaterSettings.Page page=new UpdaterSettings.Page(app,controller);controller.fail=true;page.refresh();
        assertFalse(page.updateAll.isEnabled());assertFalse(page.nightly.isEnabled());
        controller.fail=false;page.refresh();assertTrue(page.updateAll.isEnabled());assertTrue(page.nightly.isEnabled());
    }
    static TextView text(View v,String needle){
        if(v instanceof TextView&&((TextView)v).getText().toString().equals(needle))return(TextView)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView t=text(g.getChildAt(i),needle);if(t!=null)return t;}}
        return null;
    }
    static CheckBox checkbox(View v){
        if(v instanceof CheckBox)return(CheckBox)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){CheckBox b=checkbox(g.getChildAt(i));if(b!=null)return b;}}
        return null;
    }
    @Test public void finalRepositoryFingerprintConfirmationCannotBeBypassedByAddClick(){
        UpdaterSettings.SourceDraft draft=draft("fdroid","https://example.org/repo","",PIN2,true);
        UpdaterSettings.confirm(app,controller,draft,()->{});
        assertFalse(OsdDialog.OPEN.isEmpty());OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
        TextView add=text(d.getListView(),"Approve and add source");assertNotNull(add);
        add.performClick();assertEquals(0,controller.adds);
        CheckBox verified=checkbox(d.getListView());assertNotNull(verified);assertFalse(verified.isChecked());
        verified.setChecked(true);add.performClick();assertEquals(1,controller.adds);assertSame(draft,controller.added);
    }
    @Test public void newBusyStateAtConfirmationStillBlocksSourceChanges(){
        UpdaterSettings.confirm(app,controller,draft("fdroid","https://example.org/repo","",PIN2,true),()->{});
        OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
        checkbox(d.getListView()).setChecked(true);controller.busy=true;
        text(d.getListView(),"Approve and add source").performClick();assertEquals(0,controller.adds);
    }
    @Test public void githubFormHasNoManualCertificateFieldOrApprovalStep(){
        UpdaterSettings.Page page=new UpdaterSettings.Page(app,controller);
        UpdaterSettings.showForm(app,page,controller,"github",true);
        OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
        assertNotNull(text(d.getListView(),"Add source"));
        assertNull(text(d.getListView(),"Review repository fingerprint"));
        assertNull(checkbox(d.getListView()));
        assertEquals(0,controller.adds);
        text(d.getListView(),"Add source").performClick();
        assertEquals(1,controller.adds);
        assertEquals("SandwolfGames465/KitsunebiHome",controller.added.location);
    }
    @Test public void pendingApprovalForPlayNeverOffersInstallActions(){
        controller.rows.add(row(true));UpdaterSettings.Page page=new UpdaterSettings.Page(app,controller);
        UpdaterSettings.showApp(app,page,controller,"org.example.app");
        OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
        assertFalse(text(d.getListView(),"Update").isEnabled());
        assertNull(text(d.getListView(),"Review Android install approval"));
        assertEquals(0,controller.approvals);
    }
}
