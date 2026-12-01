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
  static final List<String> requests = Collections.synchronizedList(new ArrayList<String>());
  static final String BASE = "fixture://guide/";
  static class Reply {
    String text, finalUrl; boolean fail; IOException error; CountDownLatch entered, release;
    Reply(String body) { text = body; }
    InputStream stream() throws IOException {
      if (entered != null) entered.countDown();
      if (release != null) try {
        if (!release.await(8, TimeUnit.SECONDS)) throw new IOException("Fixture gate timeout");
      } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException(e); }
      if (error != null) throw error;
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
            requests.add(url.toString());
            Reply reply = replies.get(url.toString());
            if (reply == null) throw new IOException("No offline fixture for " + url);
            if (reply.finalUrl != null) this.url = new URL(reply.finalUrl);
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
    prefs.edit().clear().commit(); cache().delete(); replies.clear(); requests.clear();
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

  @Test public void failedAndEmptyGuidesKeepOldUntilValidatedNonzeroReplaces() throws Exception {
    seed(); fail("e0"); body("e1", "<tv/>"); body("e2", xml("ch2", "Fresh"));
    load(); assertEquals("Original 0", title("Channel 0")); assertEquals("Original 1", title("Channel 1"));
    assertEquals("Fresh", title("Channel 2"));
    load(); assertEquals(1, LiveData.progs.get(channel("Channel 0").id).size());
  }

  @Test public void headerAlternativesStopAtFirstValidatedNonzeroAndAllFailureKeepsItsCache() throws Exception {
    body("p0", playlist("a", "A").replace("#EXTM3U", "#EXTM3U url-tvg=\"" + BASE + "ea," + BASE + "eb\""));
    body("ea", xml("a", "First")); body("eb", xml("a", "Second")); slot(0, "p0", "");
    load(); assertEquals("First", title("A")); assertFalse(requests.contains(BASE + "eb"));
    fail("ea"); load(); assertEquals("Second", title("A"));
    body("eb", "<tv/>"); load(); assertEquals("Second", title("A"));
    LiveData.channels.clear(); LiveData.progs.clear(); load(); assertEquals("Second", title("A"));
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
  String withHeader(String header) { return playlist("a", "A").replace("#EXTM3U", "#EXTM3U " + header); }
  void fallbackSetup() {
    body("p0", withHeader("url-tvg=\"" + BASE + "fallback\""));
    body("primary", xml("a", "Primary")); body("fallback", xml("a", "Fallback")); slot(0, "p0", "primary");
  }
  @Test public void healthyPrimarySkipsHeadersAndNeverWritesSettings() throws Exception {
    fallbackSetup(); Map<String, ?> before = new HashMap<String, Object>(prefs.getAll());
    load(); assertEquals("Primary", title("A")); assertFalse(requests.contains(BASE + "fallback"));
    // Number assignment is separate existing behavior; the user's guide fields never change.
    assertEquals(before.get("live_epg_0"), prefs.getString("live_epg_0", ""));
    assertTrue(LiveData.status.contains("Slot 1 guide user loaded"));
  }
  @Test public void everyPrimaryFailureIncludingEmptyValidXmlTriesHeader() throws Exception {
    fallbackSetup();
    for (String bad : new String[]{"", "garbage", "<html/>", "<tv>", "<tv/>", "<tv></tv>", "<tv><channel id='a'/></tv>"}) {
      body("primary", bad); requests.clear(); load(); assertEquals("Fallback", title("A"));
      assertEquals(Arrays.asList(BASE + "p0", BASE + "primary", BASE + "fallback"), new ArrayList<String>(requests));
      assertTrue(LiveData.status.contains("guide user failed")); assertTrue(LiveData.status.contains("guide header loaded"));
      assertEquals(BASE + "primary", LiveData.epg(app, 0));
    }
  }
  @Test public void networkAndTimeoutAndHttpFailuresUseFallbackWithoutLeakingExceptionMessages() throws Exception {
    fallbackSetup();
    for (IOException error : new IOException[]{new IOException("https://user:SECRET@example.invalid/?token=SECRET"),
        new SocketTimeoutException("SECRET"), new FileNotFoundException("HTTP 410 https://SECRET.invalid")}) {
      Reply primary = new Reply(""); primary.error = error; replies.put(BASE + "primary", primary);
      load(); assertEquals("Fallback", title("A")); assertFalse(LiveData.status.contains("SECRET"));
      assertFalse(LiveData.status.contains(BASE));
    }
  }
  @Test public void primaryIsRetriedFirstOnEveryRefreshAndReplacesFallbackWhenRecovered() throws Exception {
    fallbackSetup(); fail("primary"); load(); assertEquals("Fallback", title("A"));
    body("primary", xml("a", "Recovered")); requests.clear(); load(); assertEquals("Recovered", title("A"));
    assertEquals(Arrays.asList(BASE + "p0", BASE + "primary"), new ArrayList<String>(requests));
    assertEquals(1, LiveData.progs.get(channel("A").id).size()); assertEquals(BASE + "primary", LiveData.epg(app, 0));
  }
  @Test public void bothHeaderAttributesAndCommaAlternativesKeepOrderAndStopAfterSuccess() throws Exception {
    body("p0", withHeader("url-tvg = ' " + BASE + "bad, " + BASE + "zero ' x-tvg-url=\"" + BASE + "good," + BASE + "unused\""));
    fail("bad"); body("zero", "<tv/>"); body("good", xml("a", "Good")); body("unused", xml("a", "Unused"));
    slot(0, "p0", ""); load(); assertEquals("Good", title("A"));
    assertEquals(Arrays.asList(BASE + "p0", BASE + "bad", BASE + "zero", BASE + "good"), new ArrayList<String>(requests));
    assertEquals("", LiveData.epg(app, 0));
  }
  @Test public void xTvgAloneSupportsCaseSingleQuotesAndUnquotedMetadata() throws Exception {
    for (String header : new String[]{"X-TVg-URL='" + BASE + "good'", "x-tvg-url=" + BASE + "good"}) {
      body("p0", withHeader(header)); body("good", xml("a", "Good")); slot(0, "p0", ""); load();
      assertEquals("Good", title("A"));
    }
  }
  @Test public void attributesInsideOtherQuotedValuesAndSimilarNamesAreNotNetworkCandidates() throws Exception {
    List<String> found = new ArrayList<String>();
    LiveData.guideHeaders("#EXTM3U note=\" url-tvg='https://unwanted.invalid' \" not-url-tvg='https://unwanted.invalid' url-tvg='first,second' x-tvg-url=third", found);
    assertEquals(Arrays.asList("first", "second", "third"), found);
    found.clear(); LiveData.guideHeaders("#EXTM3U note='unterminated url-tvg=unwanted", found); assertTrue(found.isEmpty());
  }
  @Test public void relativeMetadataUsesFinalPlaylistResponseLocation() throws Exception {
    Reply playlist = new Reply(withHeader("url-tvg='../good'")); playlist.finalUrl = BASE + "redirect/list.m3u";
    replies.put(BASE + "p0", playlist); body("good", xml("a", "Resolved")); slot(0, "p0", "");
    load(); assertEquals("Resolved", title("A")); assertEquals(Arrays.asList(BASE + "p0", BASE + "good"), new ArrayList<String>(requests));
  }
  @Test public void allZeroOrFailedAlternativesPreserveLastGoodAcrossRestartAndNeverReplaceSavedUrl() throws Exception {
    fallbackSetup(); fail("primary"); load(); assertEquals("Fallback", title("A")); byte[] good = bytes();
    body("primary", "<tv/>"); body("fallback", "<tv></tv>"); load();
    assertEquals("Fallback", title("A")); assertArrayEquals(good, bytes());
    LiveData.channels.clear(); LiveData.progs.clear(); load(); assertEquals("Fallback", title("A")); assertArrayEquals(good, bytes());
    body("fallback", xml("a", "Replacement")); load(); assertEquals("Replacement", title("A"));
    assertEquals(1, LiveData.progs.get(channel("A").id).size()); assertEquals(BASE + "primary", LiveData.epg(app, 0));
  }
  @Test public void primaryZeroWithMissingHeadersKeepsLastGoodAndReportsNoHeaderUrl() throws Exception {
    seed(); body("e0", "<tv/>"); load(); assertEquals("Original 0", title("Channel 0"));
    assertTrue(LiveData.status.contains("Slot 1 guide user failed")); assertFalse(LiveData.status.contains(BASE));
    // Fresh slot without either setting has no candidates and performs no speculative requests.
    slot(0, "p0", ""); requests.clear(); load(); assertNull(title("Channel 0"));
    assertTrue(LiveData.status.contains("Slot 1 guide header unavailable"));
    assertFalse(requests.contains(BASE + "e0"));
  }
  @Test public void fallbackProgramsAndCachedFailuresRemainIsolatedBySlotEvenWithIdenticalTvgIds() throws Exception {
    body("p0", withHeader("url-tvg='" + BASE + "a-guide'"));
    body("p1", playlist("a", "B").replace("#EXTM3U", "#EXTM3U x-tvg-url='" + BASE + "b-guide'"));
    body("a-guide", xml("a", "Only A")); body("b-guide", xml("a", "Only B")); fail("primary-a"); body("primary-b", "<tv/>");
    slot(0, "p0", "primary-a"); slot(1, "p1", "primary-b"); load(); assertEquals("Only A", title("A")); assertEquals("Only B", title("B"));
    fail("a-guide"); body("b-guide", xml("a", "New B")); load(); assertEquals("Only A", title("A")); assertEquals("New B", title("B"));
  }

  @Test public void nonmatchingOrOutOfWindowFeedCannotClearUsefulCachedResults() throws Exception {
    fallbackSetup(); load(); assertEquals("Primary", title("A"));
    body("primary", xml("other", "Wrong channel")); load(); assertEquals("Fallback", title("A"));
    body("fallback", xml("other", "Also wrong")); load(); assertEquals("Fallback", title("A"));
    assertEquals(1, LiveData.progs.get(channel("A").id).size());
  }

}
