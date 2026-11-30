package com.android.cts.kitsunebihome;

import android.content.SharedPreferences;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Real MediaPage.folders worker and UI completion, using temporary filesystem fixtures only. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, manifest=Config.NONE, packageName="com.android.cts.kitsunebihome")
@LooperMode(LooperMode.Mode.PAUSED)
public class StaleMediaStateTest {
  @Rule public TemporaryFolder temp = new TemporaryFolder();
  MainActivity activity;
  SharedPreferences prefs;

  static class Rows extends LinearLayout {
    final CountDownLatch complete = new CountDownLatch(1);
    Rows(MainActivity activity) { super(activity); setOrientation(VERTICAL); }
    @Override public void removeView(View child) {
      super.removeView(child);
      if (child instanceof TextView && "Scanning...".equals(((TextView) child).getText().toString())) complete.countDown();
    }
  }

  @Before public void setup() {
    // Attach the real Activity but avoid its unrelated updater/widget/launcher startup.
    activity = Robolectric.buildActivity(MainActivity.class).get();
    prefs = activity.getSharedPreferences("k", 0);
    prefs.edit().clear().putBoolean("default_music", false).putBoolean("default_audiobooks", false)
        .putBoolean("default_video", false).putString("homeApps", "missing.app,still.pinned")
        .putString("dock", "missing.app,,still.pinned").putStringSet("live_favs",
            new HashSet<String>(Arrays.asList("unavailable-channel", "still-favorite")))
        .putString("lib_video", "content://unavailable/video\tKeep movie")
        .putString("lib_books", "content://unavailable/books\tKeep book")
        .putString("lib_music", "content://unavailable/music\tKeep music")
        .putString("lib_audiobooks", "content://unavailable/audiobooks\tKeep audiobook").commit();
    activity.sp = prefs;
  }

  Rows scan(String kind, Map<String, ?> expected) throws Exception {
    ScrollView scroll = new ScrollView(activity);
    Rows rows = new Rows(activity);
    scroll.addView(rows);
    assertSame(scroll, MediaPage.folders(activity, kind, rows, scroll));
    assertEquals("starting the scan must not prune persisted entries", expected, prefs.getAll());
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (rows.complete.getCount() != 0 && System.nanoTime() < deadline) {
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      if (rows.complete.getCount() != 0) rows.complete.await(1, TimeUnit.MILLISECONDS);
    }
    assertEquals("background scan must reach main-thread completion, not die at Arrays.sort(null)", 0, rows.complete.getCount());
    // The completion sentinel is removed at the start of the UI runnable; idle() runs that whole runnable.
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    assertEquals("completion must not prune persisted entries", expected, prefs.getAll());
    for (int i = 0; i < rows.getChildCount(); i++)
      if (rows.getChildAt(i) instanceof TextView)
        assertNotEquals("Scanning...", ((TextView) rows.getChildAt(i)).getText().toString());
    return rows;
  }

  boolean hasText(Rows rows, String expected) {
    for (int i = 0; i < rows.getChildCount(); i++) {
      View view = rows.getChildAt(i);
      if (view instanceof TextView && ((TextView) view).getText().toString().contains(expected)) return true;
    }
    return false;
  }

  @Test public void missingLooseAudiobookDirectoryStillCompletesAndKeepsAllLibraryPreferences() throws Exception {
    File missing = new File(temp.getRoot(), "unmounted-usb");
    assertFalse(missing.exists()); assertNull(missing.listFiles());
    String entry = "file:" + missing.getAbsolutePath() + "#loose\tUSB audiobook";
    prefs.edit().putString("lib_audiobooks", entry).commit();
    Map<String, ?> before = new HashMap<String, Object>(prefs.getAll());
    for (int pass = 0; pass < 2; pass++) {
      Rows rows = scan("audiobooks", before);
      assertTrue(hasText(rows, "USB audiobook  (0 files)"));
      assertEquals(entry, prefs.getString("lib_audiobooks", ""));
    }
  }

  @Test public void missingLooseMusicAndOrdinaryMissingFolderRemainVisibleWithoutPruning() throws Exception {
    File missing = new File(temp.getRoot(), "unmounted-usb");
    String loose = "file:" + missing.getAbsolutePath() + "#loose\tUSB loose";
    String ordinary = "file:" + missing.getAbsolutePath() + "/folder\tUSB folder";
    prefs.edit().putString("lib_music", loose + "\n" + ordinary).commit();
    Map<String, ?> before = new HashMap<String, Object>(prefs.getAll());
    Rows rows = scan("music", before);
    assertTrue(hasText(rows, "USB loose  (0)")); assertTrue(hasText(rows, "USB folder  (0)"));
  }

  @Test public void returningStorageUsesSamePersistedEntryAndFindsAudioAgain() throws Exception {
    File removable = new File(temp.getRoot(), "removable");
    String entry = "file:" + removable.getAbsolutePath() + "#loose\tReturning USB";
    prefs.edit().putString("lib_music", entry).commit();
    Map<String, ?> before = new HashMap<String, Object>(prefs.getAll());
    assertTrue(hasText(scan("music", before), "Returning USB  (0)"));
    assertTrue(removable.mkdir());
    Files.write(new File(removable, "b.mp3").toPath(), new byte[]{1});
    Files.write(new File(removable, "a.flac").toPath(), new byte[]{2});
    Files.write(new File(removable, "ignore.txt").toPath(), new byte[]{3});
    File nested = new File(removable, "nested"); assertTrue(nested.mkdir());
    Files.write(new File(nested, "not-loose.mp3").toPath(), new byte[]{4});
    Rows available = scan("music", before);
    assertTrue(hasText(available, "Returning USB  (2)"));
    assertTrue(hasText(available, "a")); assertTrue(hasText(available, "b"));
    assertFalse(hasText(available, "ignore")); assertFalse(hasText(available, "not-loose"));
    assertEquals(entry, prefs.getString("lib_music", ""));
  }

  @Test public void nonDirectoryLoosePathReturningNullDoesNotAbortFollowingEntries() throws Exception {
    File notDirectory = temp.newFile("no-longer-a-directory");
    File valid = temp.newFolder("still-mounted");
    Files.write(new File(valid, "available.mp3").toPath(), new byte[]{1});
    assertNull(notDirectory.listFiles());
    String bad = "file:" + notDirectory.getAbsolutePath() + "#loose\tUnavailable";
    String good = "file:" + valid.getAbsolutePath() + "#loose\tAvailable";
    prefs.edit().putString("lib_music", bad + "\n" + good).commit();
    Map<String, ?> before = new HashMap<String, Object>(prefs.getAll());
    Rows rows = scan("music", before);
    assertTrue(hasText(rows, "Unavailable  (0)")); assertTrue(hasText(rows, "Available  (1)"));
    assertTrue(hasText(rows, "available"));
  }
}
