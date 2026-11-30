package com.android.cts.kitsunebihome;
import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Documents: EPUB container/OPF/caps/serve rules, positions, library scan, PDF smoke. Robolectric API 28, not hardware. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE,packageName="com.android.cts.kitsunebihome")
public class DocumentsTest {
  static final String CONT="<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"OEBPS/content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>";
  static String opf(int n){ StringBuilder m=new StringBuilder(),s=new StringBuilder();
    for(int i=0;i<n;i++){ m.append("<item id=\"c"+i+"\" href=\"ch"+i+".xhtml\" media-type=\"application/xhtml+xml\"/>"); s.append("<itemref idref=\"c"+i+"\"/>"); }
    m.append("<item id=\"css\" href=\"s.css\" media-type=\"text/css\"/><item id=\"x\" href=\"d.bin\" media-type=\"application/octet-stream\"/>");
    return "<?xml version=\"1.0\"?><package xmlns=\"http://www.idpf.org/2007/opf\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\" version=\"3.0\"><metadata><dc:title>My &lt;Book&gt;</dc:title></metadata><manifest>"+m+"</manifest><spine>"+s+"</spine></package>"; }
  File tmp(String n) throws IOException { return File.createTempFile(n+"___",".epub"); }
  File zip(Map<String,byte[]> e) throws IOException { File f=tmp("t"); ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f)); for(Map.Entry<String,byte[]> x:e.entrySet()){ z.putNextEntry(new ZipEntry(x.getKey())); z.write(x.getValue()); z.closeEntry(); } z.close(); return f; }
  Map<String,byte[]> good(int ch) throws Exception { Map<String,byte[]> m=new LinkedHashMap<String,byte[]>(); m.put("mimetype","application/epub+zip".getBytes()); m.put("META-INF/container.xml",CONT.getBytes());
    m.put("OEBPS/content.opf",opf(ch).getBytes("UTF-8")); for(int i=0;i<ch;i++) m.put("OEBPS/ch"+i+".xhtml",("<html><head><title>t</title></head><body><p>chapter "+i+"</p></body></html>").getBytes()); m.put("OEBPS/s.css","p{}".getBytes()); m.put("OEBPS/d.bin",new byte[]{1}); return m; }
  void bad(File f,String contains) throws Exception { try { EpubBook.open(f).close(); fail("opened"); } catch(EpubBook.EpubException e){ assertTrue(e.getMessage(),e.getMessage().toLowerCase().contains(contains.toLowerCase())); } }

  @Test public void multiChapterSpinePrefixedNamespaces() throws Exception {
    EpubBook b=EpubBook.open(zip(good(5))); assertEquals(5,b.spine.size()); assertEquals("OEBPS/ch3.xhtml",b.spine.get(3)); assertEquals("My <Book>",b.title); b.close(); }
  @Test public void encodedAndPrefixedContainerWorks() throws Exception {
    Map<String,byte[]> m=good(1); m.put("META-INF/container.xml",CONT.replace("<container","<c:container xmlns:c=\"urn:oasis:names:tc:opendocument:xmlns:container\"").replace("<rootfiles>","<c:rootfiles>").replace("</rootfiles>","</c:rootfiles>").replace("<rootfile ","<c:rootfile ").replace("</container>","</c:container>").replace(" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"","").getBytes());
    EpubBook b=EpubBook.open(zip(m)); assertEquals(1,b.spine.size()); b.close(); }
  @Test public void doctypeRefused() throws Exception { Map<String,byte[]> m=good(1); m.put("META-INF/container.xml",("<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"+CONT.substring(CONT.indexOf("<container"))).getBytes()); bad(zip(m),"doctype"); }
  @Test public void malformedAndNotZip() throws Exception { Map<String,byte[]> m=good(1); m.put("OEBPS/content.opf","<package><manifest>".getBytes()); bad(zip(m),"epub"); File f=tmp("n"); FileOutputStream o=new FileOutputStream(f); o.write("hello".getBytes()); o.close(); bad(f,"zip"); }
  @Test public void noContainerOrOpf() throws Exception { Map<String,byte[]> m=good(1); m.remove("META-INF/container.xml"); bad(zip(m),"container"); m=good(1); m.remove("OEBPS/content.opf"); bad(zip(m),"package"); }
  @Test public void drmDetectedBothQuoteStyles() throws Exception {
    String enc="<encryption xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><EncryptedData xmlns=\"http://www.w3.org/2001/04/xmlenc#\"><EncryptionMethod Algorithm = 'http://www.w3.org/2001/04/xmlenc#aes128-cbc'/></EncryptedData></encryption>";
    Map<String,byte[]> m=good(1); m.put("META-INF/encryption.xml",enc.getBytes()); bad(zip(m),"DRM");
    m=good(1); m.put("META-INF/encryption.xml",enc.replace("'http://www.w3.org/2001/04/xmlenc#aes128-cbc'","\"http://www.idpf.org/2008/embedding\"").replace(" = ","=").getBytes()); EpubBook.open(zip(m)).close(); }
  @Test public void tooManyEntriesAndBombCap() throws Exception {
    Map<String,byte[]> m=good(1); for(int i=0;i<EpubBook.MAX_ENTRIES+5;i++) m.put("f/"+i,new byte[0]); bad(zip(m),"too many");
    m=good(1); m.put("OEBPS/ch0.xhtml",new byte[EpubBook.MAX_CHAPTER+1]); EpubBook b=EpubBook.open(zip(m)); try { b.read("OEBPS/ch0.xhtml",EpubBook.MAX_CHAPTER); fail(); } catch(EpubBook.EpubException e){} b.close(); }
  @Test public void resolveRejectsUnsafe() {
    for(String h:new String[]{"../../x","a/../../../x","/etc/passwd","http://e/x","https://e/x","file:///x","javascript:1","data:text/html,1","a\\b","%2e%2e/%2e%2e/x","a/%2e%2e/%2e%2e/%2e%2e/x","%5cx","%00","a%0a","%zz","%","a%2"}) assertNull(h,EpubBook.resolve("OEBPS/",h));
    assertEquals("OEBPS/a b/c.xhtml",EpubBook.resolve("OEBPS/","a%20b/c.xhtml#frag?q")); assertEquals("x.css",EpubBook.resolve("OEBPS/","../x.css")); }

  EpubPager pager() throws Exception { Activity a=Robolectric.buildActivity(Activity.class).setup().get(); EpubPager p=new EpubPager(a); p.setBook(EpubBook.open(zip(good(3))),0,0,100); return p; }
  @Test public void serveAllowlist() throws Exception {
    EpubPager p=pager(); String B=EpubPager.BASE;
    WebResourceResponse ok=p.serve(B+"OEBPS/ch1.xhtml"); assertEquals(200,ok.getStatusCode()); assertTrue(ok.getResponseHeaders().get("Content-Security-Policy").contains("script-src 'none'"));
    String body=new String(readAll(ok.getData()),"UTF-8"); assertTrue(body.contains("chapter 1")); assertTrue(body.contains("column-width"));
    assertEquals(200,p.serve(B+"OEBPS/s.css").getStatusCode());
    for(String u:new String[]{"https://example.com/x","http://appassets.kitsunebi.invalid/b/OEBPS/ch1.xhtml",B+"OEBPS/d.bin",B+"OEBPS/missing.png",B+"../etc/passwd",B+"%2e%2e/x",B+"/etc/hosts","file:///etc/passwd","content://x/y","ftp://a/b",B+"OEBPS\\ch1.xhtml",null,B})
      assertEquals(String.valueOf(u),403,p.serve(u).getStatusCode()); }
  @Test public void noRemoteLoadPossibleWithoutBook() throws Exception { Activity a=Robolectric.buildActivity(Activity.class).setup().get(); assertEquals(403,new EpubPager(a).serve(EpubPager.BASE+"OEBPS/ch0.xhtml").getStatusCode()); }
  @Test public void titleNeverReachesHostHtmlAndInjectLast() { String s=new String(EpubPager.inject("<html><head><title>x</title></head><body/></html>".getBytes(),300,500)); assertTrue(s.indexOf("<style>")<s.indexOf("</head>")); assertTrue(s.indexOf("column-width")>0); }
  static byte[] readAll(InputStream i) throws IOException { ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[4096]; int r; while((r=i.read(b))>0) o.write(b,0,r); return o.toByteArray(); }

  @Test public void positionsRestoreAndClamp() {
    SharedPreferences sp=RuntimeEnvironment.application.getSharedPreferences("k",0); String u="content://x/doc/1";
    ReaderPosition.saveEpub(sp,u,3,4,10,140); int[] r=ReaderPosition.loadEpub(sp,u,5); assertEquals(3,r[0]); assertEquals(400,r[1]); assertEquals(140,r[2]);
    assertEquals(8,ReaderPosition.pageFromPermille(400,20)); assertEquals(4,ReaderPosition.pageFromPermille(400,10));
    assertEquals(1,ReaderPosition.loadEpub(sp,u,2)[0]); ReaderPosition.saveEpub(sp,u,0,0,1,9999); assertEquals(ReaderPosition.FONT_MAX,ReaderPosition.loadEpub(sp,u,2)[2]);
    ReaderPosition.savePdf(sp,u+"p",7); assertEquals(7,ReaderPosition.loadPdf(sp,u+"p",20)); assertEquals(2,ReaderPosition.loadPdf(sp,u+"p",3)); assertEquals(0,ReaderPosition.loadPdf(sp,"other",3));
    assertNotEquals(ReaderPosition.key("a"),ReaderPosition.key("b")); }

  @Test public void sourceAllowlist() {
    assertTrue(DocumentSource.allowed(Uri.parse("content://x/doc"))); assertFalse(DocumentSource.allowed(Uri.parse("http://example.com/a.pdf"))); assertFalse(DocumentSource.allowed(Uri.parse("https://example.com/a.pdf"))); assertFalse(DocumentSource.allowed(Uri.parse("file:///data/data/other.app/files/a.pdf"))); assertFalse(DocumentSource.allowed(Uri.parse("file:///etc/passwd"))); assertFalse(DocumentSource.allowed(null));
    assertTrue(DocumentSource.isPdf("%PDF-1".getBytes())); assertFalse(DocumentSource.isPdf("PK".getBytes())); assertTrue(DocumentSource.isZip("PK\3\4".getBytes())); }
  public static class Revoked extends android.content.ContentProvider { public boolean onCreate(){return true;} public android.database.Cursor query(Uri u,String[] a,String b,String[] c,String d){return null;} public String getType(Uri u){return null;} public Uri insert(Uri u,android.content.ContentValues v){return null;} public int delete(Uri u,String s,String[] a){return 0;} public int update(Uri u,android.content.ContentValues v,String s,String[] a){return 0;} public android.os.ParcelFileDescriptor openFile(Uri u,String m){ throw new SecurityException("revoked"); } }
  @Test public void revokedGrantGivesClearError() throws Exception {
    org.robolectric.Robolectric.buildContentProvider(Revoked.class).create("rv.revoked"); try { DocumentSource.open(RuntimeEnvironment.application,Uri.parse("content://rv.revoked/doc/1")); fail(); } catch(IOException e){ assertNotNull(e.getMessage()); } }
  @Test public void activityRejectsBadUriWithoutCrash() { Intent i=new Intent(RuntimeEnvironment.application,DocumentActivity.class).putExtra(DocumentActivity.EXTRA_URI,"http://example.com/a.pdf");
    Activity a=Robolectric.buildActivity(DocumentActivity.class,i).setup().get(); assertFalse(a.isFinishing()); a.finish(); }

  @Test public void libraryKeepsLegacyBooksAndSavedEntries() throws Exception {
    SharedPreferences sp=RuntimeEnvironment.application.getSharedPreferences("k",0);
    File root=android.os.Environment.getExternalStorageDirectory(); File l=new File(root,"Kitsunebi/Books"), d=new File(root,"Kitsunebi/Documents"); l.mkdirs(); d.mkdirs();
    new File(l,"old.epub").createNewFile(); new File(l,"note.txt").createNewFile(); new File(d,"new.pdf").createNewFile();
    sp.edit().putString("lib_books","content://x/doc/9\tsaved.pdf\nbroken").apply();
    Set<String> books=new HashSet<String>(), docs=new HashSet<String>();
    for(DocumentLibrary.Item x:DocumentLibrary.scan(RuntimeEnvironment.application,sp,"books")) books.add(x.name);
    for(DocumentLibrary.Item x:DocumentLibrary.scan(RuntimeEnvironment.application,sp,"documents")) docs.add(x.name);
    assertTrue(books.contains("old.epub")); assertFalse(books.contains("new.pdf")); assertFalse(books.contains("saved.pdf"));
    assertTrue(docs.contains("new.pdf")); assertTrue(docs.contains("saved.pdf")); assertFalse(docs.contains("old.epub"));
    assertFalse(books.contains("note.txt")); assertFalse(docs.contains("note.txt")); assertTrue(new File(l,"old.epub").exists());
    sp.edit().putBoolean("default_books",false).putBoolean("default_documents",false).apply();
    assertTrue(DocumentLibrary.scan(RuntimeEnvironment.application,sp,"books").isEmpty());
    docs.clear(); for(DocumentLibrary.Item x:DocumentLibrary.scan(RuntimeEnvironment.application,sp,"documents")) docs.add(x.name);
    assertEquals(Collections.singleton("saved.pdf"),docs);
    assertEquals("content://x/doc/9\tsaved.pdf\nbroken",sp.getString("lib_books",""));
  }

  /** PDF smoke only if the Robolectric shadow supports PdfRenderer; otherwise states that clearly. */
  @Test public void pdfTwoPageSmoke() throws Exception {
    File f=File.createTempFile("tpdf",".pdf"); FileOutputStream o=new FileOutputStream(f);
    String[] objs={"<</Type/Catalog/Pages 2 0 R>>","<</Type/Pages/Kids[3 0 R 4 0 R]/Count 2>>","<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 300]>>","<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 300]>>"};
    StringBuilder sb=new StringBuilder("%PDF-1.4\n"); for(int i=0;i<objs.length;i++) sb.append((i+1)+" 0 obj\n"+objs[i]+"\nendobj\n"); sb.append("trailer<</Root 1 0 R/Size 5>>\n%%EOF\n"); o.write(sb.toString().getBytes()); o.close();
    android.graphics.pdf.PdfRenderer r=null; String why=null; ParcelFileDescriptor pfd=ParcelFileDescriptor.open(f,ParcelFileDescriptor.MODE_READ_ONLY);
    try { r=new android.graphics.pdf.PdfRenderer(pfd); }
    catch(RuntimeException|LinkageError t){ why="PdfRenderer constructor unsupported by Robolectric shadow: "+t; }
    if (r==null) pfd.close();
    org.junit.Assume.assumeTrue(why,r!=null);
    assertEquals(2,r.getPageCount()); r.close();
    Activity a=Robolectric.buildActivity(Activity.class).setup().get(); PdfPageView v=new PdfPageView(a); v.zoomIn(); v.fit(); assertFalse(v.next()); v.close(); }

  @Test public void panBoundsDirectionMatchesKeys() {
    // dir is the sign of the pan change. RIGHT key pans negative: allowed until pan reaches -max, then page must turn.
    assertTrue(PdfPageView.canMove(0,100,-1)); assertTrue(PdfPageView.canMove(0,100,1));
    assertFalse(PdfPageView.canMove(-100,100,-1)); assertTrue(PdfPageView.canMove(-100,100,1));
    assertFalse(PdfPageView.canMove(100,100,1)); assertTrue(PdfPageView.canMove(100,100,-1));
    assertFalse(PdfPageView.canMove(0,0,-1)); assertFalse(PdfPageView.canMove(0,0,1)); }
  @Test public void claimOnlyNewest() { java.util.concurrent.atomic.AtomicReference<android.graphics.Bitmap> r=new java.util.concurrent.atomic.AtomicReference<android.graphics.Bitmap>(); android.graphics.Bitmap a=android.graphics.Bitmap.createBitmap(2,2,android.graphics.Bitmap.Config.ARGB_8888),b=android.graphics.Bitmap.createBitmap(2,2,android.graphics.Bitmap.Config.ARGB_8888); r.set(a); r.set(b); assertFalse(PdfPageView.claim(r,a)); assertSame(b,r.get()); assertTrue(PdfPageView.claim(r,b)); assertNull(r.get()); }
  @Test public void scanDirBudgetStops() throws Exception {
    File d=java.nio.file.Files.createTempDirectory("bud").toFile(); for(int i=0;i<10;i++) new File(d,"n"+i+".txt").createNewFile();
    DocumentLibrary.Budget b=new DocumentLibrary.Budget(); b.nodes=DocumentLibrary.MAX_NODES-2;
    java.util.List<DocumentLibrary.Item> out=new java.util.ArrayList<DocumentLibrary.Item>();
    DocumentLibrary.scanDir(d,0,"g",out,b);
    assertTrue(out.isEmpty()); assertEquals(DocumentLibrary.MAX_NODES,b.nodes); assertTrue(b.spent()); }
  @Test public void scanIsBounded() throws Exception {
    SharedPreferences sp=RuntimeEnvironment.application.getSharedPreferences("k",0);
    File d=new File(android.os.Environment.getExternalStorageDirectory(),"Kitsunebi/Documents"); d.mkdirs();
    for(int i=0;i<DocumentLibrary.MAX_ITEMS+50;i++) new File(d,"f"+i+".pdf").createNewFile();
    StringBuilder sb=new StringBuilder(); for(int i=0;i<5000;i++) sb.append("content://x/doc/"+i+"\ts"+i+".pdf\n");
    sp.edit().putString("lib_books",sb.toString()).apply();
    assertTrue(DocumentLibrary.scan(RuntimeEnvironment.application,sp,"documents").size()<=DocumentLibrary.MAX_ITEMS); }
}
