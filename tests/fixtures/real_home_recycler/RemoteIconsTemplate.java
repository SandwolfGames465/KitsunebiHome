package com.android.cts.kitsunebihome;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real RemoteProfiles.drawable over real aapt2-compiled ri_* vectors. SDK__SDK__ (Robolectric, not hardware). */
@RunWith(RobolectricTestRunner.class) @Config(sdk=__SDK__,manifest=Config.NONE,qualifiers="xhdpi")__GFX__
public class RemoteIconsTemplate {
  Context c = RuntimeEnvironment.getApplication();
  static final int TINT = 0xffff9a2e;
  static String[] ALL = {"back","channel_down","channel_up","disney","down","fast_forward","free_tv","guide","home","inputs","left","live","menu","mic","mouse","mute","netflix","paramount","play_pause","power","right","rewind","select","settings","up","volume_down","volume_up","youtube"};
  JSONObject sets() throws Exception {
    java.io.InputStream in = c.getAssets().open("remote_profiles.json");
    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[4096]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n);
    return new JSONObject(o.toString("UTF-8")).getJSONObject("iconSets");
  }
  @Test public void all28VectorsExistAndInflate() {
    assertEquals(28, ALL.length);
    for (String id : ALL) {
      int rid = c.getResources().getIdentifier("ri_" + id, "drawable", c.getPackageName());
      assertTrue("missing ri_" + id, rid != 0);
      Drawable d = c.getDrawable(rid);
      assertTrue(id + " is " + d, d instanceof VectorDrawable);
      assertTrue(d.getIntrinsicWidth() > 0);
    }
  }
  @Test public void profileButtonsUseVectorWithSizeAndBounds() throws Exception {
    JSONObject sets = sets(); int checked = 0;
    String[][] pairs = {{"firetv","firetv"},{"googletv","googletv"},{"onn_old","onn_old"}};
    for (String[] p : pairs) {
      RemoteProfiles.select(c, p[0]);
      JSONObject g = sets.getJSONObject(p[1]).getJSONObject("glyphs");
      for (Iterator<String> it = g.keys(); it.hasNext();) {
        String id = it.next(); Drawable d = RemoteProfiles.drawable(c, id, TINT);
        assertNotNull(d);
        int px = Math.round(48 * c.getResources().getDisplayMetrics().density);
        assertEquals(px, d.getBounds().width()); assertEquals(px, d.getBounds().height());
        if (g.getString(id).isEmpty()) { assertFalse(p[0] + "/" + id + " has no button, must not use vector", d instanceof VectorDrawable); }
        else { assertTrue(p[0] + "/" + id, d instanceof VectorDrawable); checked++; }
      }
    }
    assertTrue(checked > 40);
  }
  @Test public void unknownButtonFallsBackToTextDrawable() {
    RemoteProfiles.select(c, "firetv");
    Drawable d = RemoteProfiles.drawable(c, "no_such_button", TINT);
    assertNotNull(d); assertFalse(d instanceof VectorDrawable);
    assertEquals("", RemoteProfiles.glyph(c, "no_such_button"));
  }
  @Test public void labelsAndGlyphTextUnchanged() throws Exception {
    JSONObject l = sets().getJSONObject("firetv").getJSONObject("labels");
    assertEquals("Profile / person", l.getString("mouse")); assertEquals("Input / star", l.getString("inputs"));
    RemoteProfiles.select(c, "firetv");
    assertEquals("Profile / person", RemoteProfiles.buttonLabel(c, "mouse"));
  }
  int px(Bitmap b, double ux, double uy) { return b.getPixel((int) (ux / 24 * b.getWidth()), (int) (uy / 24 * b.getHeight())); }
  Bitmap render(String id) {
    Drawable d = c.getDrawable(c.getResources().getIdentifier("ri_" + id, "drawable", c.getPackageName())).mutate(); d.setTint(TINT); d.setTintMode(PorterDuff.Mode.SRC_IN);
    Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 96, 96); d.draw(new Canvas(b)); return b;
  }
  boolean tinted(int p) { return Color.alpha(p) > 200 && Math.abs(Color.red(p) - 0xff) < 8 && Math.abs(Color.green(p) - 0x9a) < 8 && Math.abs(Color.blue(p) - 0x2e) < 8; }
  @Test public void renderedPixelsTintAndHoles() {
    if (!__RENDER__) return;
    for (String id : ALL) { Bitmap b = render(id); int n = 0; for (int y = 0; y < 96; y++) for (int x = 0; x < 96; x++) if (tinted(b.getPixel(x, y))) n++; assertTrue(id + " painted " + n, n > 60); }
    assertTrue("home body", tinted(px(render("home"), 7, 17)));
    assertTrue("select dot", tinted(px(render("select"), 12, 12))); assertTrue("select ring", tinted(px(render("select"), 3.2, 12)));
    assertTrue("gear tooth ring", tinted(px(render("settings"), 12, 5.5)));
    assertEquals("gear hole", 0, Color.alpha(px(render("settings"), 12, 12)));
    assertTrue("tv frame", tinted(px(render("live"), 4, 11))); assertEquals("tv screen hole", 0, Color.alpha(px(render("live"), 12, 11)));
    assertTrue("youtube body", tinted(px(render("youtube"), 5, 8))); assertEquals("youtube play hole", 0, Color.alpha(px(render("youtube"), 12, 12)));
    assertEquals("free_tv hole", 0, Color.alpha(px(render("free_tv"), 12, 14)));
  }
}
