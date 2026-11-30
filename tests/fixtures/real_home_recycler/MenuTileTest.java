package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import java.util.ArrayList;
import java.util.Arrays;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import org.robolectric.shadows.ShadowService;
import static org.robolectric.Shadows.shadowOf;

/** Fake only SystemUI's final TileService binder APIs. The real menu/permission policy runs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={24,28,34}, manifest=Config.NONE, packageName="com.android.cts.kitsunebihome",
  shadows=MenuTileTest.CompatibleTileShadow.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class MenuTileTest {
  // Robolectric 4.14's stock ShadowTileService does not extend ShadowService,
  // so the real TileService.onDestroy and Service.onDestroy chain cannot cast
  // its shadow. Preserve the framework inheritance without shadowing any
  // application code or bypassing the real MenuTileService cleanup.
  @Implements(value=TileService.class, minSdk=24)
  public static class CompatibleTileShadow extends ShadowService {}

  public static class FakeTile extends MenuTileService {
    final ArrayList<String> events = new ArrayList<>();
    boolean locked, rejectCollapse;
    Dialog shown;
    Intent grant;
    Runnable unlocked;
    @Override void requestUnlock(Runnable ready) { events.add("unlock"); unlocked=ready; }
    @Override boolean deviceLocked() { return locked; }
    @Override void collapseWithDialog(Dialog d) {
      events.add("collapse-request");
      if (rejectCollapse) throw new SecurityException("SystemUI unavailable");
      shown = d;
      d.show();
      events.add("collapse-return");
    }
    @Override void openOverlay() { events.add("open-overlay"); super.openOverlay(); }
    @Override void launchOverlayGrant() {
      events.add("grant"); grant = overlayGrantIntent(getPackageName());
    }
  }

  Application app;
  FakeTile tile;
  boolean tileDestroyed;
  @Before public void before() {
    app = RuntimeEnvironment.getApplication();
    GlobalOsd.dismiss(); OsdDialog.dismissAll();
    HomeKeyService.instance = null; HomeKeyService.connected = false;
    ShadowSettings.setCanDrawOverlays(true);
    tile = Robolectric.buildService(FakeTile.class).create().get();
    tileDestroyed = false;
  }
  @After public void after() {
    destroyTile(); GlobalOsd.dismiss(); OsdDialog.dismissAll();
    idle();
    HomeKeyService.instance = null; HomeKeyService.connected = false;
  }
  void destroyTile() {
    if (!tileDestroyed) { tileDestroyed=true; tile.onDestroy(); }
  }
  void idle() { shadowOf(Looper.getMainLooper()).idle(); }

  @Test public void collapseRequestReturnsBeforeRealMenuOpensWithoutAnyActivity() {
    tile.onClick();
    assertEquals(Arrays.asList("collapse-request","collapse-return"), tile.events);
    assertFalse(GlobalOsd.visible());
    idle();
    assertEquals(Arrays.asList("collapse-request","collapse-return","open-overlay"),tile.events);
    assertTrue(GlobalOsd.visible());
    assertFalse(tile.shown.isShowing());
    assertNull(shadowOf(app).getNextStartedActivity());
    assertNull(tile.grant);
  }
  @Test public void unrelatedForegroundActivityIsNotReplaced() {
    org.robolectric.android.controller.ActivityController<Activity> foreground =
      Robolectric.buildActivity(Activity.class).setup().visible();
    try {
      tile.onClick(); idle();
      assertFalse(foreground.get().isFinishing());
      assertTrue(GlobalOsd.visible());
      assertNull(shadowOf(foreground.get()).getNextStartedActivity());
      assertNull(shadowOf(app).getNextStartedActivity());
    } finally { foreground.pause().stop().destroy(); }
  }
  @Test public void noSafeOverlayRouteOpensOnlyExplicitSystemGrant() {
    ShadowSettings.setCanDrawOverlays(false);
    tile.onClick(); idle();
    assertEquals(Arrays.asList("grant"),tile.events);
    assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,tile.grant.getAction());
    assertEquals("package:"+app.getPackageName(),tile.grant.getDataString());
    assertTrue((tile.grant.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    assertNull(tile.grant.getComponent());
    assertFalse(GlobalOsd.visible());
  }
  @Test public void connectedAccessibilityHostDoesNotNeedOverlayGrant() {
    ShadowSettings.setCanDrawOverlays(false);
    HomeKeyService host = Robolectric.setupService(HomeKeyService.class);
    HomeKeyService.instance = host; HomeKeyService.connected = true;
    try {
      tile.onClick(); idle();
      assertTrue(GlobalOsd.visible()); assertNull(tile.grant);
      assertEquals(android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        GlobalOsd.paramsForTest().type);
    } finally {
      HomeKeyService.instance=null; HomeKeyService.connected=false; host.onDestroy();
    }
  }
  @Test public void duplicateTapWhileCollapsePendingDoesNotCreateSecondWindow() {
    tile.onClick(); Dialog first=tile.shown; tile.onClick(); idle();
    assertSame(first,tile.shown);
    assertEquals(Arrays.asList("collapse-request","collapse-return","open-overlay"),tile.events);
  }
  @Test public void lostGrantBetweenClickAndDispatchDoesNotLaunchActivity() {
    tile.onClick(); ShadowSettings.setCanDrawOverlays(false); idle();
    assertFalse(GlobalOsd.visible()); assertNull(tile.grant);
    assertFalse(tile.events.contains("open-overlay"));
    assertFalse(tile.shown.isShowing());
    assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void lockAppearingDuringDispatchPreventsMenu() {
    tile.onClick(); tile.locked=true; idle();
    assertFalse(GlobalOsd.visible()); assertFalse(tile.shown.isShowing());
    assertFalse(tile.events.contains("open-overlay"));
  }
  @Test public void destructionCancelsPendingDispatchAndCleansBridge() {
    tile.onClick(); destroyTile(); idle();
    assertFalse(GlobalOsd.visible()); assertFalse(tile.shown.isShowing());
    assertFalse(tile.events.contains("open-overlay"));
  }
  @Test public void stopListeningDoesNotCancelPendingMenu() {
    tile.onClick(); tile.onStopListening(); idle();
    assertTrue(GlobalOsd.visible()); assertFalse(tile.shown.isShowing());
  }
  @Test public void serviceDestructionDoesNotDismissApplicationOwnedMenu() {
    tile.onClick(); idle(); assertTrue(GlobalOsd.visible());
    destroyTile(); assertTrue(GlobalOsd.visible());
  }
  @Test public void collapseFailureFailsClosedWithoutActivityFallback() {
    tile.rejectCollapse=true; tile.onClick(); idle();
    assertFalse(GlobalOsd.visible()); assertNull(tile.grant);
    assertEquals(Arrays.asList("collapse-request"),tile.events);
    assertNull(shadowOf(app).getNextStartedActivity());
  }
  @Test public void lockedClickWaitsForSuccessfulUnlockBeforeCollapse() {
    tile.locked=true; tile.onClick(); idle();
    assertEquals(Arrays.asList("unlock"),tile.events);
    assertFalse(GlobalOsd.visible()); assertNull(tile.grant);
    tile.locked=false; tile.unlocked.run(); idle();
    assertEquals(Arrays.asList("unlock","collapse-request","collapse-return","open-overlay"),tile.events);
    assertTrue(GlobalOsd.visible());
  }
  @Test public void canceledUnlockDoesNotOpenMenuOrPermissionScreen() {
    tile.locked=true; tile.onClick(); idle();
    assertEquals(Arrays.asList("unlock"),tile.events);
    assertFalse(GlobalOsd.visible()); assertNull(tile.grant);
  }
  @Test public void unlockedCallbackAfterDestroyDoesNothing() {
    tile.locked=true; tile.onClick(); destroyTile();
    tile.locked=false; tile.unlocked.run(); idle();
    assertEquals(Arrays.asList("unlock"),tile.events);
    assertFalse(GlobalOsd.visible()); assertNull(tile.grant);
  }
  @Test public void grantIntentIsSystemSettingsOnlyOnEverySupportedApi() {
    Intent intent=MenuTileService.overlayGrantIntent("com.example.test");
    assertEquals(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,intent.getAction());
    assertEquals("package:com.example.test",intent.getDataString());
    assertNull(intent.getComponent());
    assertNull(intent.getSelector());
  }
}
