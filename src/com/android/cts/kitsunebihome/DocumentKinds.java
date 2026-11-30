package com.android.cts.kitsunebihome;

import java.util.Locale;

/** Disjoint library types. Office formats launch an installed viewer, not the EPUB reader. */
final class DocumentKinds {
  static final int UNKNOWN = 0, EPUB = 1, PDF = 2, OFFICE = 3;
  private static final String[][] FORMATS = {
    {"epub", "application/epub+zip"}, {"pdf", "application/pdf"},
    {"doc", "application/msword"},
    {"docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"},
    {"xls", "application/vnd.ms-excel"},
    {"xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"},
    {"ppt", "application/vnd.ms-powerpoint"},
    {"pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"},
    {"odt", "application/vnd.oasis.opendocument.text"},
    {"ods", "application/vnd.oasis.opendocument.spreadsheet"},
    {"odp", "application/vnd.oasis.opendocument.presentation"},
    {"rtf", "application/rtf"}, {"csv", "text/csv"}
  };
  static String mime(String name) {
    if (name == null) return null;
    String n = name.toLowerCase(Locale.US);
    for (String[] f : FORMATS) if (n.endsWith("." + f[0])) return f[1];
    return null;
  }
  static int type(String name, String mime) {
    String m = mime(name);
    if (m == null && mime != null) m = mime.toLowerCase(Locale.US).split(";", 2)[0].trim();
    if ("application/epub+zip".equals(m)) return EPUB;
    if ("application/pdf".equals(m)) return PDF;
    if ("text/rtf".equals(m)) return OFFICE;
    for (int i = 2; i < FORMATS.length; i++) if (FORMATS[i][1].equals(m)) return OFFICE;
    return UNKNOWN;
  }
  static boolean accepts(String kind, int type) {
    return "books".equals(kind) ? type == EPUB : "documents".equals(kind) && (type == PDF || type == OFFICE);
  }
  static String[] pickerMimes(String kind) {
    if ("books".equals(kind)) return new String[]{"application/epub+zip"};
    String[] out = new String[FORMATS.length];
    for (int i = 1; i < FORMATS.length; i++) out[i - 1] = FORMATS[i][1];
    out[out.length - 1] = "text/rtf";
    return out;
  }
}
