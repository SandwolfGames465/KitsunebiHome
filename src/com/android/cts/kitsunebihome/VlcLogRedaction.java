package com.android.cts.kitsunebihome;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Worker-only redaction. Decode an index view, never the text we retain. */
final class VlcLogRedaction {
  private static final String HIDDEN = "[redacted]";
  private static final String EDGE="(?<![\\p{L}\\p{N}_])";
  private static final Pattern URL = Pattern.compile("(?i)"+EDGE+
      "(?:[a-z][a-z0-9+.-]*:(?=[^\\s<>\"'])|//(?=[^\\s<>\"']))");
  private static final String LABEL="[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?";
  private static final Pattern ADDRESS = Pattern.compile("(?i)"+EDGE+"(?:"
      +"\\[(?:[0-9a-f:.]+)(?:%[\\p{L}\\p{N}_-]+)?\\](?::[0-9]+)?"
      +"|[0-9a-f]*:[0-9a-f]*:[0-9a-f:.]*(?:%[\\p{L}\\p{N}_-]+)?"
      +"|[0-9]{1,3}(?:\\.[0-9]{1,3}){3}"
      +"|(?:"+LABEL+"\\.)+\\p{L}[\\p{L}\\p{N}-]{0,62}"
      +"|"+LABEL+":[0-9]{1,5})(?![\\p{L}\\p{N}_-])");
  private static final Pattern ASSIGN = Pattern.compile(
      "(?i)(password|passwd|pwd|token|key|secret|credential|authorization)[\\x22']?[ \\t]*(?:=|:)[ \\t]*");
  private static final Pattern HEADER = Pattern.compile("(?m)(^[ \\t]*[!#$%&'*+.^_`|~0-9A-Za-z-]+[ \\t]*:(?!//))[^\\r\\n]*(?:(?:\\r?\\n|\\r)[ \\t]+[^\\r\\n]*)*");
  private static final Pattern INLINE = Pattern.compile(
      "(?i)(\\b(?:authorization|proxy-authorization|cookie|set-cookie|referer|user-agent|x-api-key)[ \\t]*:)[^\\r\\n]*(?:(?:\\r?\\n|\\r)[ \\t]+[^\\r\\n]*)*");
  private static final Pattern DUMP_HEADER=Pattern.compile("(?im)(?:incoming response|outgoing request|HTTP header)[ \\t]*:[ \\t]*([!#$%&'*+.^_`|~0-9A-Za-z-]+[ \\t]*:)[^\\r\\n]*(?:(?:\\r?\\n|\\r)[ \\t]+[^\\r\\n]*)*");
  private static final Pattern REQUEST = Pattern.compile("(?im)\\b[A-Z]{3,12}[ \\t]+(/[^\\r\\n]*?)[ \\t]+HTTP/");
  private static final Pattern HTTP = Pattern.compile("(?i)(?:http|access|tls|gnutls|adaptive|hls|dash|tcp)");
  private VlcLogRedaction() {}

  static String clean(String module, String input) {
    if (input.isEmpty()) return input;
    View v = new View(input);
    if(v.unresolved)return "[over-encoded record omitted]";
    boolean[] hidden = new boolean[input.length()];
    boolean[] links = new boolean[input.length()];
    markLinks(v,links,URL,true);
    markLinks(v,links,ADDRESS,false);
    Matcher request=REQUEST.matcher(v.text);
    while(request.find())v.hide(links,request.start(1),request.end(1));
    redactHeaders(v, hidden, INLINE);
    redactHeaders(v, hidden, DUMP_HEADER);
    boolean http = HTTP.matcher(module).find() || v.text.contains("HTTP/1.") || v.text.contains("HTTP/2");
    if (http || v.text.indexOf('\n') >= 0 || v.text.indexOf('\r') >= 0) redactHeaders(v, hidden, HEADER);
    if (http && !v.text.isEmpty() && (v.text.charAt(0) == ' ' || v.text.charAt(0) == '\t'))
      v.hide(hidden, 0, v.text.length());
    Matcher m = ASSIGN.matcher(v.text);
    while (m.find()) {
      int from = m.end(), end = from;
      if (from < v.text.length() && (v.text.charAt(from) == '"' || v.text.charAt(from) == '\'')) {
        char quote = v.text.charAt(end++);
        while (end < v.text.length()) {
          char c = v.text.charAt(end++);
          if (c == quote) break;
          if (c == '\\' && end < v.text.length()) end++;
        }
      } else {
        while (end < v.text.length() && !Character.isWhitespace(v.text.charAt(end))
            && "&;,<>".indexOf(v.text.charAt(end)) < 0) end++;
      }
      if (end < v.text.length() && v.encoded(end))
        v.hideToken(hidden, from, input);
      else v.hide(hidden, from, end);
    }
    StringBuilder result = new StringBuilder(input.length());
    for (int n = 0; n < input.length();) {
      if (links[n]) {
        result.append("[url]");
        do { n++; } while (n<input.length() && links[n]);
      } else if(hidden[n]) {
        result.append(HIDDEN);
        do { n++; } while(n<input.length() && hidden[n] && !links[n]);
      } else result.append(input.charAt(n++));
    }
    return result.toString();
  }

  static final class Stream {
    private boolean sensitiveFragment;
    private String lastModule="";
    void reset(){sensitiveFragment=false;lastModule="";}
    String clean(String module,String input){
      if(!lastModule.equals(module))sensitiveFragment=false;
      lastModule=module;
      View v=new View(input);
      boolean network=HTTP.matcher(module).find();
      boolean continuation=sensitiveFragment && !input.isEmpty()
          && (Character.isWhitespace(v.text.charAt(0)) || !HEADER.matcher(v.text).find());
      sensitiveFragment=(network || INLINE.matcher(v.text).find() || DUMP_HEADER.matcher(v.text).find()) &&
          (HEADER.matcher(v.text).find() || INLINE.matcher(v.text).find() || DUMP_HEADER.matcher(v.text).find()
           || (ASSIGN.matcher(v.text).find() && v.text.matches("(?s).*[=:][ \\t]*$")));
      if(continuation){sensitiveFragment=true;return HIDDEN;}
      if(input.isEmpty())sensitiveFragment=false;
      return VlcLogRedaction.clean(module,input);
    }
  }

  private static void markLinks(View v,boolean[] links,Pattern pattern,boolean scheme){
    Matcher m=pattern.matcher(v.text);
    int next=0;
    while(next<v.text.length() && m.find(next)){
      int end=m.end();
      if(scheme || end<v.text.length() && "/:?#@".indexOf(v.text.charAt(end))>=0){
        while(end<v.text.length() &&
            (v.encoded(end) || !Character.isWhitespace(v.text.charAt(end))
              && "<>\"'".indexOf(v.text.charAt(end))<0))end++;
      }
      v.hide(links,m.start(),end);
      next=end;
    }
  }

  private static void redactHeaders(View v, boolean[] hidden, Pattern rule) {
    Matcher m = rule.matcher(v.text);
    while (m.find()) v.hide(hidden, m.end(1), m.end());
  }

  private static final class View {
    String text;
    boolean unresolved;
    final int[] start, end;
    View(String value) {
      text = value; start = new int[value.length()]; end = new int[value.length()];
      for (int i = 0; i < start.length; i++) { start[i] = i; end[i] = i + 1; }
      for (int round = 0; round < 4 && (text.indexOf('%') >= 0 || text.indexOf("\\/")>=0); round++) {
        StringBuilder decoded = new StringBuilder(text.length());
        boolean changed = false;
        for (int i = 0; i < text.length();) {
          int at = decoded.length();
          char c = text.charAt(i);
          int last = i;
          if (c == '\\' && i+1<text.length() && text.charAt(i+1)=='/') {
            c='/';last++;changed=true;
          } else if (c == '%' && i + 2 < text.length()) {
            int a = Character.digit(text.charAt(i + 1), 16), b = Character.digit(text.charAt(i + 2), 16);
            if (a >= 0 && b >= 0 && a < 8) { c = (char)(a * 16 + b); last += 2; changed = true; }
          }
          decoded.append(c);
          start[at] = start[i]; end[at] = end[last];
          i = last + 1;
        }
        if (!changed) break;
        text = decoded.toString();
      }
      for(int i=0;i+2<text.length();i++){
        if(text.charAt(i)=='%'&&Character.digit(text.charAt(i+1),16)>=0
            &&Character.digit(text.charAt(i+1),16)<8&&Character.digit(text.charAt(i+2),16)>=0){unresolved=true;break;}
      }
    }
    boolean encoded(int i) { return end[i] - start[i] > 1; }
    void hideToken(boolean[] mask, int from, String raw) {
      int lo = start[from], hi = lo;
      while (hi < raw.length() && !Character.isWhitespace(raw.charAt(hi))
          && "<>\"'".indexOf(raw.charAt(hi)) < 0) hi++;
      java.util.Arrays.fill(mask, lo, hi, true);
    }
    void hide(boolean[] mask, int lo, int hi) {
      if (lo < hi) java.util.Arrays.fill(mask, start[lo], end[hi - 1], true);
    }
  }
}
