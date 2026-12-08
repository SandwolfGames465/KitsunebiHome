package com.android.cts.kitsunebihome;

import android.app.Application;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={28,34},manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UpdaterAvailabilityUiTest {
    Application app;
    @Before public void before(){
        app=RuntimeEnvironment.getApplication();UpdaterAvailability.pending=false;
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
    }
    @After public void after(){GlobalOsd.dismiss();OsdDialog.dismissAll();UpdaterBadge.ACTIVE.clear();}
    UpdaterBadge badge(View v,boolean menu){UpdaterBadge b=new UpdaterBadge(v,menu);b.attached=true;b.run();return b;}
    @Test public void updaterEntryUsesVisibleOriginalWarningAndAccessibleDescription(){
        TextView row=new TextView(app);row.setText(UpdaterSettings.LABEL);row.setFocusable(true);row.setClickable(true);
        UpdaterBadge b=badge(row,false);
        assertNull(row.getCompoundDrawablesRelative()[2]);
        UpdaterAvailability.pending=true;b.run();
        assertTrue(row.getCompoundDrawablesRelative()[2] instanceof UpdateWarningDrawable);
        assertEquals(UpdaterSettings.LABEL+", updates available",row.getContentDescription());
        assertEquals(UpdaterSettings.LABEL,row.getText().toString());
        UpdaterAvailability.pending=false;b.run();
        assertNull(row.getCompoundDrawablesRelative()[2]);assertEquals(UpdaterSettings.LABEL,row.getContentDescription());
    }
    @Test public void badgeRefreshKeepsOriginalRowClickAndRemoteFocus(){
        LinearLayout root=new LinearLayout(app);root.setFocusableInTouchMode(true);
        TextView row=new TextView(app);row.setFocusable(true);row.setClickable(true);root.addView(row);
        AtomicInteger clicks=new AtomicInteger();row.setOnClickListener(v->clicks.incrementAndGet());
        row.requestFocus();boolean focused=row.hasFocus();UpdaterBadge b=badge(row,false);
        for(boolean pending:new boolean[]{true,false,true}){
            UpdaterAvailability.pending=pending;b.run();assertSame(row,root.getChildAt(0));
            assertTrue(row.isClickable());assertTrue(row.isFocusable());assertEquals(focused,row.hasFocus());
        }
        row.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));
        row.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER));
        // performClick exercises the original listener regardless of unattached-view key dispatch.
        int count=clicks.get();assertTrue(row.performClick());assertEquals(count+1,clicks.get());
    }
    @Test public void menuKeeps48dpHitTargetPaddingAndClickRoute(){
        MainActivity a=Robolectric.buildActivity(MainActivity.class).get();
        ImageView menu=LauncherControls.menuButton(a);
        assertEquals(a.dp(48),menu.getLayoutParams().width);assertEquals(a.dp(48),menu.getLayoutParams().height);
        assertEquals(a.dp(12),menu.getPaddingLeft());assertTrue(menu.isFocusable());assertTrue(menu.isClickable());
        UpdaterBadge b=badge(menu,true);UpdaterAvailability.pending=true;b.run();
        assertEquals("Launcher menu, updates available",menu.getContentDescription());
        assertTrue(menu.performClick());assertTrue(GlobalOsd.visible());
    }
    @Test public void actualMenuDrawableOverlaysSmallRedVectorOnlyWhenPending(){
        MainActivity a=Robolectric.buildActivity(MainActivity.class).get();
        Drawable d=LauncherControls.menuButton(a).getDrawable();d.setBounds(0,0,48,48);
        Bitmap plain=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
        UpdaterAvailability.pending=false;d.draw(new Canvas(plain));
        Bitmap marked=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);
        UpdaterAvailability.pending=true;d.draw(new Canvas(marked));
        int red=0;
        for(int y=0;y<48;y++)for(int x=0;x<48;x++)if(marked.getPixel(x,y)==UpdateWarningDrawable.RED){
            red++;assertTrue(x>=24);assertTrue(y<24);assertNotEquals(UpdateWarningDrawable.RED,plain.getPixel(x,y));
        }
        assertTrue("Original triangle actually rendered",red>20);
    }
    @Test public void warningVectorContainsRedTriangleAndWhiteBang(){
        UpdateWarningDrawable d=new UpdateWarningDrawable();d.setBounds(0,0,96,96);
        Bitmap bitmap=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);d.draw(new Canvas(bitmap));
        assertEquals(UpdateWarningDrawable.RED,bitmap.getPixel(48,20));
        assertEquals(Color.WHITE,bitmap.getPixel(48,40));
        assertEquals(Color.WHITE,bitmap.getPixel(48,72));
        assertEquals(Color.TRANSPARENT,bitmap.getPixel(0,0));
    }
    @Test public void topLevelControlPanelHasUpdaterWithoutDroppingExistingRoutes(){
        int count=0;boolean general=false,live=false;
        for(LauncherControls.MenuEntry e:LauncherControls.topLevelModel(app))assertNotEquals("updater",e.section);
        for(LauncherControls.MenuEntry e:LauncherControls.kitsunebiModel(app)){
            if("updater".equals(e.section)){count++;assertEquals(UpdaterSettings.LABEL,e.label);}
            general|="general".equals(e.section);live|="live".equals(e.section);
        }
        assertEquals(1,count);assertTrue(general);assertTrue(live);assertTrue(GlobalOsd.allowedSection("updater"));
    }
    TextView row(View v){
        if(v instanceof TextView&&"Kitsunebi Settings".contentEquals(((TextView)v).getText()))return(TextView)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView t=row(g.getChildAt(i));if(t!=null)return t;}}
        return null;
    }
    @Test public void renderedControlPanelMarksUpdaterEntryInPlace()throws Exception{
        UpdaterStore store=new UpdaterStore(app);
        UpdaterStore.Entry pending=UpdaterStore.Entry.github("org.example.ui", "example", "repo", "");
        pending.updatePending=true;pending.availableVersion=999;pending.availableName="999.0";store.put(pending);
        assertTrue(GlobalOsd.open(app));TextView updater=row(GlobalOsd.panelForTest());assertNotNull(updater);
        UpdaterAvailability.pending=true;UpdaterBadge.changed();shadowOf(Looper.getMainLooper()).idle();
        assertTrue(updater.getCompoundDrawablesRelative()[2] instanceof UpdateWarningDrawable);
        assertSame(updater,row(GlobalOsd.panelForTest()));
        store.edit(state->state.entries.get("org.example.ui").updatePending=false);
        UpdaterAvailability.pending=false;UpdaterBadge.changed();shadowOf(Looper.getMainLooper()).idle();
        assertNull(updater.getCompoundDrawablesRelative()[2]);
    }
    @Test public void globalChangeUsesCachedMemoryWithoutStoreReads(){
        TextView row=new TextView(app);UpdaterBadge b=badge(row,false);UpdaterBadge.ACTIVE.add(b);
        UpdaterAvailability.pending=true;UpdaterBadge.changed();shadowOf(Looper.getMainLooper()).idle();
        assertTrue(row.getCompoundDrawablesRelative()[2] instanceof UpdateWarningDrawable);
        b.onViewDetachedFromWindow(row);assertFalse(UpdaterBadge.ACTIVE.contains(b));
    }
}
