package com.android.cts.kitsunebihome;
import java.io.File;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
final class VlcFullLogTest {
  static void check(boolean ok){if(!ok)throw new AssertionError();}
  public static void main(String[] args)throws Exception{
    String[] inputs={
      "opened https://name:LEAK@host/path?credential=LEAK next",
      "opened https://name:foo%20LEAK@host/path?anything=foo%20LEAK next",
      "PASSWORD = 'LEAK space' TOKEN=LEAK key=LEAK",
      "%2554oKeN%253dLEAK",
      "{\"TOKEN\":\"LEAK\"}",
      "GET /example?value=foo%20LEAK HTTP/1.1",
      "GET / HTTP/1.1\r\nX-Custom: LEAK\r\n LEAK\r\nAuthorization: Bearer LEAK"};
    for(String in:inputs)check(!VlcLogRedaction.clean("http",in).contains("LEAK"));
    check(VlcLogRedaction.clean("decoder","frame late by 13 ms 日本語").equals("frame late by 13 ms 日本語"));
    String[] urls={
      "HtTpS://user:pw@private.invalid/LEAK?next=RtMp://nested.invalid/LEAK",
      "(UDP://@239.2.3.4:1234/LEAK),",
      "<sRt://[2001:db8:1::a]:9000/LEAK>",
      "custom+vlc:LEAK",
      "hTTps%253A%252F%252Fprivate%252Einvalid%252FLEAK",
      "\"https:\\/\\/private.invalid\\/LEAK\"",
      "203.0.113.7:4200/LEAK",
      "[fe80::dead%25eth0]:8080/LEAK",
      "2001:db8:85a3::8a2e:370:7334/LEAK",
      "stream.local:5001/LEAK",
      "playlist:8000/LEAK",
      "//private.invalid/LEAK",
      "GET /LEAK?nested=http%3a%2f%2fprivate.invalid HTTP/1.1"};
    for(String url:urls){
      String clean=VlcLogRedaction.clean("decoder","try "+url+" then retry");
      check(clean.contains("[url]")&&!clean.contains("LEAK")&&!clean.contains("private")&&clean.endsWith(" then retry"));
    }
    check(VlcLogRedaction.clean("decoder","before <rTmP://h.invalid/live> after").equals("before <[url]> after"));
    check(VlcLogRedaction.clean("decoder","at 192.0.2.11 and media.example").equals("at [url] and [url]"));
    VlcLogRedaction.Stream stream=new VlcLogRedaction.Stream();
    check(!stream.clean("http","X-Custom: LEAK").contains("LEAK"));
    check(!stream.clean("http","   LEAK").contains("LEAK"));
    check(stream.clean("player","EndReached").equals("EndReached"));
    File dir=new File(args[0],"spool");
    VlcLogSpool spool=new VlcLogSpool(dir);
    byte[] body=new byte[VlcLogSpool.CHUNK];
    String tail="-a-00000000000";
    String first="0000000000000000001"+tail+"1.log";
    String second="0000000000000000001"+tail+"2.log";
    String third="0000000000000000001"+tail+"3.log";
    spool.put(first,"LOGCHUNK\n",body);
    File claimed=spool.claim();check(claimed.getName().equals(first));check(spool.claim()==null);
    spool.release(claimed,false);check(spool.claim().equals(claimed));spool.release(claimed,false);
    spool.put(second,"LOGCHUNK\n",body);spool.put(third,"LOGCHUNK\n",body);
    check(!new File(dir,first).exists()&&dir.list().length==2);
    check(new String(Files.readAllBytes(new File(dir,third).toPath()),0,60,StandardCharsets.UTF_8).contains("before this chunk=1"));
    File old=spool.claim();check(old.getName().equals(second));spool.release(old,true);check(!old.exists());
    spool.prune(2);check(spool.claim()==null);
    String earlier="0000000000000000002-f-000000000001.log";
    String later="0000000000000000002-a-000000000001.log";
    String latest="0000000000000000002-b-000000000001.log";
    spool.put(earlier,"LOGCHUNK\\n",body);check(new File(dir,earlier).setLastModified(1000));
    spool.put(later,"LOGCHUNK\\n",body);check(new File(dir,later).setLastModified(2000));
    File inFlight=spool.claim();check(inFlight.getName().equals(earlier));
    spool.put(latest,"LOGCHUNK\\n",body);
    check(new File(dir,earlier).exists()&&!new File(dir,later).exists());
    spool.release(inFlight,true);check(!new File(dir,earlier).exists());
    spool.clear();check(spool.claim()==null);
    System.out.println("VLC full-log redaction, retry identity, rollover and expiry checks passed");
  }
}
