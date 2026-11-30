package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.DialogInterface;
import android.util.AtomicFile;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Shared persisted policy. Read the tiny atomic file fresh, including in :player. */
final class ClockFormat {
  static final String KEY="clockFormat";
  static final String[] LABELS={"System", "Military", "ISO", "US", "EU", "Time only", "Date only",
      "System with seconds", "Military with seconds", "ISO with seconds", "US with seconds",
      "EU with seconds", "Time only with seconds", "System with weekday", "System with weekday and seconds"};
  static AtomicFile file(Context c){return new AtomicFile(new File(c.getFilesDir(),"clock_format.txt"));}
  static int get(Context c) {
    try {FileInputStream in=file(c).openRead();try {int n=Integer.parseInt(new String(read(in),"US-ASCII"));return valid(n);}finally{in.close();}}
    catch(Exception missing){return 0;}
  }
  static byte[] read(InputStream in)throws IOException {
    ByteArrayOutputStream out=new ByteArrayOutputStream();int b;
    while((b=in.read())!=-1){if(out.size()>=8)throw new IOException("format too long");out.write(b);}return out.toByteArray();
  }
  static int valid(int n){return n>=0 && n<LABELS.length?n:0;}
  static boolean set(Context c,int n) {
    AtomicFile f=file(c);FileOutputStream out=null;
    try {out=f.startWrite();out.write(Integer.toString(valid(n)).getBytes("US-ASCII"));f.finishWrite(out);}
    catch(IOException e){if(out!=null)f.failWrite(out);return false;}
    // Also invalidate the launcher's normal preference snapshot.
    c.getSharedPreferences("k",0).edit().putInt(KEY,valid(n)).commit();LauncherSync.changed(c);return true;
  }
  static boolean seconds(int n){return n>=7 && n<=12 || n==14;}
  static boolean seconds(Context c){return seconds(get(c));}
  static Locale locale(Context c){Locale l=c.getResources().getConfiguration().locale;return l==null?Locale.getDefault():l;}
  static String osTime(Context c,boolean seconds) {
    return android.text.format.DateFormat.getBestDateTimePattern(locale(c),
        android.text.format.DateFormat.is24HourFormat(c)?(seconds?"Hms":"Hm"):(seconds?"hms":"hm"));
  }
  static int base(int n){if(n>=7 && n<=12)return n==7?0:n-7;return n>=13?0:n;}
  static String timePattern(Context c,int n) {
    boolean s=seconds(n);switch(base(n)){
      case 1:return s?"HHmmss 'hrs'":"HHmm 'hrs'";
      case 2:case 4:return s?"HH:mm:ss":"HH:mm";
      case 3:return s?"h:mm:ss a":"h:mm a";
      default:return osTime(c,s);
    }
  }
  static Locale formatLocale(Context c,int n){int b=base(n);return b>=1 && b<=4?Locale.US:locale(c);}
  static SimpleDateFormat timeFormatter(Context c){int n=get(c);return new SimpleDateFormat(timePattern(c,n),formatLocale(c,n));}
  static String time(Context c,long when){return timeFormatter(c).format(new Date(when));}
  static String full(Context c,long when){
    int n=get(c),b=base(n);String t=timePattern(c,n),p;
    switch(b){
      case 1:p="d MMMM yyyy "+t;break;
      case 2:p="yyyy-MM-dd "+t;break;
      case 3:p="EEE, MMM d "+t;break;
      case 4:p="dd/MM/yyyy "+t;break;
      case 5:p=t;break;
      default:
        String date=android.text.format.DateFormat.getBestDateTimePattern(locale(c),n>=13?"yMMMMEEEEd":"yMMMMd");
        p=b==6?date:date+" "+t;
    }
    return new SimpleDateFormat(p,formatLocale(c,n)).format(new Date(when));
  }
  static String strip(Context c,long when,String ip){return (ip==null || ip.isEmpty()?"":"IP: "+ip+" - ")+full(c,when);}
  static long delay(Context c,long now){long unit=seconds(c)?1000:60000;return unit-Math.floorMod(now,unit);}
  static void menu(final Context c){
    new OsdDialog.Builder(c).setTitle("Clock format").setSingleChoiceItems(LABELS,get(c),new DialogInterface.OnClickListener(){
      public void onClick(DialogInterface d,int n){if(!set(c,n))android.widget.Toast.makeText(c,"Could not save clock format",android.widget.Toast.LENGTH_SHORT).show();d.dismiss();}
    }).setNegativeButton("Cancel",null).show();
  }
}
