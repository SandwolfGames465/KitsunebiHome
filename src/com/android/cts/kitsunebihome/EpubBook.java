package com.android.cts.kitsunebihome;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;

/** Read-only EPUB container: ZIP + container.xml + OPF spine. Treats everything inside as untrusted. */
final class EpubBook implements Closeable {
  static final class EpubException extends IOException { EpubException(String m) { super(m); } }

  static final int MAX_ENTRIES = 5000;
  static final int MAX_XML = 1 << 20;          // container/OPF
  static final int MAX_CHAPTER = 8 << 20;
  static final int MAX_RESOURCE = 24 << 20;
  static final long MAX_DECLARED_TOTAL = 1L << 30;
  static final int MAX_SPINE = 4000;

  private final ZipFile zip;
  private final Map<String, ZipEntry> entries = new HashMap<String, ZipEntry>();
  final List<String> spine = new ArrayList<String>();
  final Map<String, String> types = new HashMap<String, String>();   // normalized path -> media type
  String title = "";

  private EpubBook(ZipFile z) { zip = z; }

  static EpubBook open(File f) throws IOException {
    ZipFile z;
    try { z = new ZipFile(f); } catch (ZipException e) { throw new EpubException("Not a valid EPUB (bad ZIP archive)"); }
    EpubBook b = new EpubBook(z);
    try { b.load(); } catch (XmlPullParserException e) { z.close(); throw new EpubException("EPUB metadata is malformed"); } catch (IOException e) { z.close(); throw e; } catch (RuntimeException e) { z.close(); throw new EpubException("Malformed EPUB: " + e.getMessage()); }
    return b;
  }

  private void load() throws IOException, XmlPullParserException {
    int n = 0; long total = 0;
    Enumeration<? extends ZipEntry> en = zip.entries();
    while (en.hasMoreElements()) {
      ZipEntry e = en.nextElement();
      if (++n > MAX_ENTRIES) throw new EpubException("EPUB has too many files");
      if (e.isDirectory()) continue;
      long sz = e.getSize();
      if (sz > MAX_DECLARED_TOTAL - total) throw new EpubException("EPUB is too large when unpacked");
      if (sz > 0) total += sz;
      String nm = resolve("", e.getName());
      if (nm != null) entries.put(nm, e);
    }
    if (entries.containsKey("META-INF/encryption.xml")) checkEncryption(read("META-INF/encryption.xml", MAX_XML));
    byte[] c = read("META-INF/container.xml", MAX_XML);
    if (c == null) throw new EpubException("Not an EPUB (no container.xml)");
    String opf = null;
    XmlPullParser p = parser(c);
    for (int t = p.getEventType(); t != XmlPullParser.END_DOCUMENT; t = p.next()) {
      if (t == XmlPullParser.START_TAG && "rootfile".equals(p.getName()) && opf == null) opf = p.getAttributeValue(null, "full-path");
    }
    if (opf == null) throw new EpubException("EPUB has no package document");
    opf = resolve("", opf);
    if (opf == null || !entries.containsKey(opf)) throw new EpubException("EPUB package document is missing");
    parseOpf(opf);
    if (spine.isEmpty()) throw new EpubException("EPUB has no readable chapters");
  }

  static void checkEncryption(byte[] xml) throws IOException, XmlPullParserException {
    XmlPullParser p = parser(xml);
    for (int t = p.getEventType(); t != XmlPullParser.END_DOCUMENT; t = p.next()) {
      if (t == XmlPullParser.START_TAG && "EncryptionMethod".equals(p.getName())) {
        String a = p.getAttributeValue(null, "Algorithm");
        if (a == null || (!a.equals("http://www.idpf.org/2008/embedding") && !a.equals("http://ns.adobe.com/pdf/enc#RC")))
          throw new EpubException("This EPUB is DRM-protected and cannot be opened");
      }
    }
  }

  private void parseOpf(String opf) throws IOException, XmlPullParserException {
    String base = opf.indexOf('/') < 0 ? "" : opf.substring(0, opf.lastIndexOf('/') + 1);
    XmlPullParser p = parser(read(opf, MAX_XML));
    Map<String, String[]> manifest = new HashMap<String, String[]>();
    List<String> idrefs = new ArrayList<String>();
    boolean inTitle = false;
    for (int t = p.getEventType(); t != XmlPullParser.END_DOCUMENT; t = p.next()) {
      if (t == XmlPullParser.START_TAG) {
        String nm = p.getName();
        if ("item".equals(nm)) {
          String id = p.getAttributeValue(null, "id"), href = p.getAttributeValue(null, "href"), mt = p.getAttributeValue(null, "media-type");
          String path = href == null ? null : resolve(base, href);
          if (id != null && path != null && mt != null && entries.containsKey(path)) { manifest.put(id, new String[]{path, mt}); types.put(path, mt.toLowerCase(Locale.US)); }
        } else if ("itemref".equals(nm)) {
          String r = p.getAttributeValue(null, "idref"); if (r != null && !"no".equals(p.getAttributeValue(null, "linear"))) idrefs.add(r);
        } else if ("title".equals(nm) && title.length() == 0) inTitle = true;
      } else if (t == XmlPullParser.TEXT && inTitle) { title = p.getText().trim(); if (title.length() > 200) title = title.substring(0, 200); }
      else if (t == XmlPullParser.END_TAG) inTitle = false;
    }
    for (String r : idrefs) {
      String[] m = manifest.get(r);
      if (m != null && isHtml(m[1]) && spine.size() < MAX_SPINE) spine.add(m[0]);
    }
  }

  static boolean isHtml(String mt) {
    String m = mt.toLowerCase(Locale.US);
    return m.equals("application/xhtml+xml") || m.equals("text/html");
  }

  /** Parser with DTD processing off. A DOCTYPE in container/OPF is refused outright. */
  static XmlPullParser parser(byte[] data) throws IOException {
    if (data == null) throw new EpubException("EPUB is missing a required file");
    try {
      XmlPullParserFactory f = XmlPullParserFactory.newInstance();
      f.setNamespaceAware(true);
      XmlPullParser p = f.newPullParser();
      try { p.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false); } catch (Exception ignore) {}
      String s = new String(data, "UTF-8");
      if (s.indexOf("<!DOCTYPE") >= 0 || s.indexOf("<!ENTITY") >= 0) throw new EpubException("EPUB metadata contains a DOCTYPE and was refused");
      p.setInput(new StringReader(s));
      p.next();
      return p;
    } catch (EpubException e) { throw e; }
    catch (Exception e) { throw new EpubException("EPUB metadata is malformed"); }
  }

  boolean has(String path) { return entries.containsKey(path); }

  /** Reads an entry with a hard cap on actual decompressed bytes. Returns null when absent. */
  byte[] read(String path, int cap) throws IOException {
    ZipEntry e = entries.get(path);
    if (e == null) return null;
    if (e.getSize() > cap) throw new EpubException("File inside EPUB is too large: " + path);
    InputStream in = zip.getInputStream(e);
    try {
      ByteArrayOutputStream out = new ByteArrayOutputStream(e.getSize() > 0 ? (int) e.getSize() : 4096);
      byte[] buf = new byte[8192]; int r; long tot = 0;
      while ((r = in.read(buf)) > 0) { tot += r; if (tot > cap) throw new EpubException("File inside EPUB is too large when unpacked: " + path); out.write(buf, 0, r); }
      return out.toByteArray();
    } finally { in.close(); }
  }

  public void close() { try { zip.close(); } catch (IOException ignore) {} }

  /**
   * Resolves an href against a base directory ("" or "dir/"). Returns a normalized in-archive path or null
   * when it is absolute, has a scheme, uses backslashes, control chars, or climbs above the archive root.
   */
  static String resolve(String baseDir, String href) {
    if (href == null) return null;
    int h = href.indexOf('#'); if (h >= 0) href = href.substring(0, h);
    int q = href.indexOf('?'); if (q >= 0) href = href.substring(0, q);
    if (href.length() == 0) return null;
    String d = decode(href);
    if (d == null) return null;
    if (d.indexOf('\\') >= 0 || d.startsWith("/") || d.matches("^[A-Za-z][A-Za-z0-9+.-]*:.*")) return null;
    for (int i = 0; i < d.length(); i++) if (d.charAt(i) < 0x20 || d.charAt(i) == 0x7f) return null;
    ArrayList<String> out = new ArrayList<String>();
    String full = baseDir + d;
    for (String s : full.split("/", -1)) {
      if (s.length() == 0 || s.equals(".")) continue;
      if (s.equals("..")) { if (out.isEmpty()) return null; out.remove(out.size() - 1); continue; }
      out.add(s);
    }
    if (out.isEmpty()) return null;
    StringBuilder sb = new StringBuilder();
    for (String s : out) { if (sb.length() > 0) sb.append('/'); sb.append(s); }
    return sb.toString();
  }

  private static String decode(String s) {
    if (s.indexOf('%') < 0) return s;
    try {
      ByteArrayOutputStream b = new ByteArrayOutputStream();
      byte[] all = s.getBytes("UTF-8");
      for (int i = 0; i < all.length; i++) {
        if (all[i] == '%') {
          if (i + 2 >= all.length) return null;
          b.write(Integer.parseInt(new String(all, i + 1, 2, "UTF-8"), 16)); i += 2;
        } else b.write(all[i]);
      }
      return new String(b.toByteArray(), "UTF-8");
    } catch (Exception e) { return null; }
  }
}
