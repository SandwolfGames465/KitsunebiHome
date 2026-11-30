package com.android.cts.kitsunebihome;

import android.app.Application;
import android.content.SharedPreferences;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Production loader/cache/numbering, offline in-memory URL transport. No real network or devices. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, manifest=Config.NONE, packageName="com.android.cts.kitsunebihome")
public class StaleGuideStateTest {
  static final Map<String, Reply> replies = new ConcurrentHashMap<String, Reply>();
  static final String BASE = "fixture://guide/";
  static class Reply {
    String text; boolean fail; CountDownLatch entered, release;
    Reply(String body) { text = body; }
    InputStream stream() throws IOException {
      if (entered != null) entered.countDown();
      if (release != null) try {
        if (!release.await(8, TimeUnit.SECONDS)) throw new IOException("Fixture gate timeout");
      } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException(e); }
      if (fail) throw new IOException("Simulated source failure");
      return new ByteArrayInputStream(text.getBytes("UTF-8"));
    }
  }
  @BeforeClass public static void transport() {
    URL.setURLStreamHandlerFactory(protocol -> !"fixture".equals(protocol) ? null : new URLStreamHandler() {
      protected URLConnection openConnection(URL url) {
        return new HttpURLConnection(url) {
          public void connect() {}
          public boolean usingProxy() { return false; }
          public void disconnect() {}
          public InputStream getInputStream() throws IOException {
            Reply reply = replies.get(url.toString());
            if (reply == null) throw new IOException("No offline fixture for " + url);
            return reply.stream();
          }
        };
      }
    });
  }
  Application app; SharedPreferences prefs;
  void body(String path, String text) { replies.put(BASE + path, new Reply(text)); }
  void fail(String path) { Reply reply = new Reply(""); reply.fail = true; replies.put(BASE + path, reply); }
  void slot(int slot, String playlist, String guide) {
    LiveData.setSlot(app, slot, playlist.isEmpty() ? "" : BASE + playlist, guide.isEmpty() ? "" : BASE + guide);
  }
  String playlist(String id, String name) {
    return "#EXTM3U\n#EXTINF:-1 tvg-id=\"" + id + "\"," + name + "\nhttps://stream.invalid/" + id + "\n";
  }
  String xml(String id, String title) {
    SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US);
    long now = System.currentTimeMillis();
    return "<tv><programme channel=\"" + id + "\" start=\"" + fmt.format(new Date(now - 60000))
        + "\" stop=\"" + fmt.format(new Date(now + 3600000)) + "\"><title>" + title + "</title></programme></tv>";
  }
  void load() throws Exception {
    CountDownLatch done = new CountDownLatch(1);
    LiveData.load(app, done::countDown);
    assertTrue("loader completed", done.await(10, TimeUnit.SECONDS));
    assertTrue(LiveData.ready); assertFalse(LiveData.loading);
  }
  LiveData.Channel channel(String name) {
    synchronized (LiveData.channels) {
      for (LiveData.Channel ch : LiveData.channels) if (name.equals(ch.name)) return ch;
    }
    return null;
  }
  String title(String name) {
    LiveData.Channel ch = channel(name); assertNotNull(name, ch);
    LiveData.Prog[] pair = LiveData.nowNext(ch.id, System.currentTimeMillis());
    return pair[0] == null ? null : pair[0].title;
  }
  File cache() { return new File(app.getFilesDir(), "live_cache.tsv"); }
  byte[] bytes() throws Exception { return Files.readAllBytes(cache().toPath()); }
  void seed() throws Exception {
    for (int i = 0; i < 3; i++) {
      body("p" + i, playlist("ch" + i, "Channel " + i));
      body("e" + i, xml("ch" + i, "Original " + i));
      slot(i, "p" + i, "e" + i);
    }
    load(); assertEquals(3, LiveData.channels.size());
  }
  @Before public void setup() {
    app = RuntimeEnvironment.getApplication(); prefs = app.getSharedPreferences("k", 0);
    prefs.edit().clear().commit(); cache().delete(); replies.clear();
    LiveData.channels.clear(); LiveData.progs.clear(); LiveData.loadCallbacks.clear();
    LiveData.configuration = 0; LiveData.loading = false; LiveData.ready = false;
    ChannelOrder.bundled = new ChannelOrder();
  }
  @After public void cleanup() { ChannelOrder.bundled = null; }

  @Test public void totalFailureKeepsChannelsProgramsCacheAndRegistryIdempotently() throws Exception {
    seed(); byte[] good = bytes(); String numbers = prefs.getString("chanNumbers", "");
    Map<String, String> byName = new HashMap<String, String>();
    for (LiveData.Channel ch : LiveData.channels) byName.put(ch.name, ch.number);
    for (int i = 0; i < 3; i++) fail("p" + i);
    for (int pass = 0; pass < 3; pass++) {
      load(); assertEquals(3, LiveData.channels.size()); assertArrayEquals(good, bytes());
      assertEquals(numbers, prefs.getString("chanNumbers", ""));
      for (int i = 0; i < 3; i++) {
        assertEquals("Original " + i, title("Channel " + i));
        assertEquals(byName.get("Channel " + i), channel("Channel " + i).number);
      }
    }
    assertTrue(LiveData.status.contains("playlist failed"));
  }

  @Test public void partialPlaylistFailurePreservesOnlyFailedSlot() throws Exception {
    seed(); String oldNumber = channel("Channel 1").number;
    fail("p1"); body("p0", playlist("new", "Replacement")); body("e0", xml("new", "New programme"));
    body("p2", "#EXTM3U\n");
    load();
    assertEquals(2, LiveData.channels.size()); assertNull(channel("Channel 0")); assertNull(channel("Channel 2"));
    assertEquals("New programme", title("Replacement")); assertEquals("Original 1", title("Channel 1"));
    assertEquals(oldNumber, channel("Channel 1").number);
  }

  @Test public void successfulEmptyPlaylistIsAuthoritativeAndTombstonesRemain() throws Exception {
    seed(); String registry = prefs.getString("chanNumbers", "");
    for (int i = 0; i < 3; i++) body("p" + i, "#EXTM3U\n");
    load(); assertTrue(LiveData.channels.isEmpty()); assertTrue(LiveData.progs.isEmpty()); assertEquals(0, bytes().length);
    assertEquals(registry, prefs.getString("chanNumbers", ""));
    body("p1", playlist("ch1", "Channel 1")); load();
    assertEquals(1, LiveData.channels.size()); assertEquals(registry, prefs.getString("chanNumbers", ""));
  }

  @Test public void removedAndReplacedSourcesAreNeverResurrected() throws Exception {
    seed(); slot(1, "", ""); slot(2, "replacement", "e2"); fail("replacement"); fail("p0");
    load(); assertEquals(1, LiveData.channels.size()); assertNotNull(channel("Channel 0"));
    assertNull(channel("Channel 1")); assertNull(channel("Channel 2"));
    load(); assertEquals(1, LiveData.channels.size());
  }

  @Test public void diskLastGoodSurvivesFreshProcessFailure() throws Exception {
    seed(); byte[] good = bytes(); LiveData.channels.clear(); LiveData.progs.clear();
    for (int i = 0; i < 3; i++) fail("p" + i);
    load(); assertEquals(3, LiveData.channels.size()); assertEquals("Original 2", title("Channel 2"));
    assertArrayEquals(good, bytes());
  }

  @Test public void malformedPlaylistIsFailureNotAuthoritativeEmpty() throws Exception {
    seed(); body("p0", "<html>login required</html>");
    body("p1", "#EXTM3U\n#EXTINF:-1,Truncated\n"); body("p2", "");
    load(); assertEquals(3, LiveData.channels.size()); assertEquals("Original 0", title("Channel 0"));
    assertEquals("Original 1", title("Channel 1")); assertEquals("Original 2", title("Channel 2"));
  }

  @Test public void failedGuideKeepsOldButSuccessfulEmptyGuideClearsOnlyItsOwn() throws Exception {
    seed(); fail("e0"); body("e1", "<tv/>"); body("e2", xml("ch2", "Fresh"));
    load(); assertEquals("Original 0", title("Channel 0")); assertNull(title("Channel 1"));
    assertEquals("Fresh", title("Channel 2"));
    load(); assertEquals(1, LiveData.progs.get(channel("Channel 0").id).size());
  }

  @Test public void multipleGuideSourcesPreserveOnlyTheFailedFeed() throws Exception {
    body("p0", playlist("a", "A").replace("#EXTM3U", "#EXTM3U url-tvg=\"" + BASE + "ea," + BASE + "eb\"")
        + playlist("b", "B").replace("#EXTM3U\n", ""));
    body("ea", xml("a", "Old A")); body("eb", xml("b", "Old B")); slot(0, "p0", "");
    load(); assertEquals("Old A", title("A")); assertEquals("Old B", title("B"));
    fail("ea"); body("eb", "<tv/>");
    load(); assertEquals("Old A", title("A")); assertNull(title("B"));
    LiveData.channels.clear(); LiveData.progs.clear(); load();
    assertEquals("Old A", title("A")); assertNull(title("B"));
  }

  @Test public void malformedXmlCannotLeakPartiallyParsedPrograms() throws Exception {
    seed(); body("e1", "<html/>");
    for (String suffix : new String[]{"<broken>", "", "<tv>"}) {
      body("e0", xml("ch0", "Must not publish").replace("</tv>", suffix));
      load(); assertEquals("Original 0", title("Channel 0")); assertEquals("Original 1", title("Channel 1"));
    }
  }

  @Test public void guideReplacementDoesNotReuseRemovedGuideData() throws Exception {
    seed(); slot(0, "p0", "other"); fail("other"); fail("p1");
    load(); assertNull(title("Channel 0")); assertEquals("Original 1", title("Channel 1"));
  }

  @Test public void guideIdsAreScopedToPlaylistSlot() throws Exception {
    body("p0", playlist("same", "A")); body("p1", playlist("same", "B"));
    body("e0", xml("same", "Only A")); body("e1", xml("same", "Only B"));
    slot(0, "p0", "e0"); slot(1, "p1", "e1"); load();
    assertEquals("Only A", title("A")); assertEquals("Only B", title("B"));
    fail("e0"); body("e1", xml("same", "New B")); load();
    assertEquals("Only A", title("A")); assertEquals("New B", title("B"));
  }

  @Test public void staleConfigurationCannotPublishOrWriteNumberRegistry() throws Exception {
    seed(); Reply blocked = new Reply(playlist("obsolete", "Obsolete"));
    blocked.entered = new CountDownLatch(1); blocked.release = new CountDownLatch(1);
    replies.put(BASE + "p0", blocked); CountDownLatch done = new CountDownLatch(1);
    LiveData.load(app, done::countDown); assertTrue(blocked.entered.await(8, TimeUnit.SECONDS));
    body("current", playlist("current", "Current")); slot(0, "current", "");
    blocked.release.countDown(); assertTrue(done.await(10, TimeUnit.SECONDS));
    assertNotNull(channel("Current")); assertNull(channel("Obsolete"));
    List<LiveData.Channel> stale = LiveData.parseM3u(new StringReader(playlist("obsolete", "Obsolete")), 0, new ArrayList<String>());
    assertFalse(prefs.getString("chanNumbers", "").contains(stale.get(0).id));
    assertFalse(new String(bytes(), "UTF-8").contains("Obsolete"));
  }

  void legacyCache() throws Exception {
    StringBuilder text = new StringBuilder();
    for (String row : new String(bytes(), "UTF-8").split("\n")) {
      String[] fields = row.split("\t", -1);
      for (int i = 0; i < 12; i++) { if (i > 0) text.append('\t'); text.append(fields[i]); }
      text.append('\n');
    }
    Files.write(cache().toPath(), text.toString().getBytes("UTF-8"));
    // Simulate an upgrade from a version which predates durable invalidation/provenance.
    SharedPreferences.Editor edit = prefs.edit();
    for (int i = 0; i < 3; i++) edit.remove("live_legacy_changed_" + i).remove("live_legacy_guide_changed_" + i);
    edit.commit(); LiveData.channels.clear(); LiveData.progs.clear();
  }

  @Test public void legacyAllFailureKeepsOriginalDiskBytesWithoutInventingIdentity() throws Exception {
    seed(); legacyCache(); byte[] original = bytes(); String registry = prefs.getString("chanNumbers", "");
    for (int i = 0; i < 3; i++) fail("p" + i);
    load(); load(); assertEquals(3, LiveData.channels.size()); assertArrayEquals(original, bytes());
    assertEquals(registry, prefs.getString("chanNumbers", "")); assertEquals("Original 0", title("Channel 0"));
    assertTrue(LiveData.status.contains("source identity unverified"));
    for (LiveData.Channel channel : LiveData.channels) assertTrue(channel.playlistSource.isEmpty());
  }

  @Test public void legacyUnknownRowsAreNotMergedIntoPartialAuthoritativeRefresh() throws Exception {
    seed(); legacyCache(); fail("p1"); body("p2", "#EXTM3U\n"); load();
    assertEquals(1, LiveData.channels.size()); assertNotNull(channel("Channel 0")); assertNull(channel("Channel 1"));
    assertFalse(channel("Channel 0").playlistSource.isEmpty());
  }

  @Test public void legacyExplicitSourceEditIsDurablyExcludedEvenAfterRestart() throws Exception {
    seed(); legacyCache(); slot(0, "new-source", "e0"); slot(1, "", ""); fail("new-source"); fail("p2");
    load(); assertEquals(1, LiveData.channels.size()); assertNotNull(channel("Channel 2"));
    LiveData.channels.clear(); LiveData.progs.clear(); load();
    assertEquals(1, LiveData.channels.size()); assertNotNull(channel("Channel 2"));
    assertNull(channel("Channel 0")); assertNull(channel("Channel 1"));
  }

  @Test public void validSettingsFavoritesDockLibrariesAndMissingEntriesStayUntouched() throws Exception {
    seed();
    Set<String> favorites = new HashSet<String>(Arrays.asList("missing-channel", channel("Channel 0").id));
    prefs.edit().putStringSet("live_favs", favorites).putString("homeApps", "missing.app,installed.app")
        .putString("dock", "missing.app,,installed.app").putString("lib_music", "content://offline/tree/1\tUSB")
        .putString("lib_video", "content://offline/video\tMovie").putString("lib_books", "content://offline/book\tBook")
        .putBoolean("default_music", false).putInt("cols", 7).commit();
    Map<String, ?> before = new HashMap<String, Object>(prefs.getAll());
    for (int i = 0; i < 3; i++) fail("p" + i);
    load(); load(); assertEquals(before, prefs.getAll()); assertEquals(favorites, LiveData.favs(app));
  }
}
