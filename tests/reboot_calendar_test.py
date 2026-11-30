#!/usr/bin/env python3
"""Compile and execute the exact production local-calendar policy, without shell/backends."""
import pathlib, subprocess, tempfile
root=pathlib.Path(__file__).resolve().parents[1]
src=(root/"src/com/android/cts/kitsunebihome/RebootSchedule.java").read_text()
policy=src[src.index("  static String date("):src.index("  static AlarmManager alarms(")]
test=r'''
import java.util.*;
public class RebootCalendarTest {
  static long time(String s) throws Exception {return java.time.Instant.parse(s).toEpochMilli();}
  static void check(boolean b){if(!b)throw new AssertionError();}
  public static void main(String[] args)throws Exception{
    TimeZone ny=TimeZone.getTimeZone("America/New_York");
    long spring=time("2027-03-14T05:00:00Z");
    check(RebootCalendar.next(spring,ny,2,30,64,"")==time("2027-03-21T06:30:00Z"));
    long fall=time("2027-11-07T04:00:00Z");
    check(RebootCalendar.next(fall,ny,1,30,64,"")==time("2027-11-07T06:30:00Z"));
    check(RebootCalendar.next(time("2027-11-07T05:45:00Z"),ny,1,30,64,"2027-11-07")==time("2027-11-14T06:30:00Z"));
    check(RebootCalendar.next(time("2026-11-30T12:00:00Z"),ny,8,0,1,"")==time("2026-11-30T13:00:00Z"));
    check(RebootCalendar.next(time("2026-11-30T13:00:00Z"),ny,8,0,1,"")==time("2026-12-07T13:00:00Z"));
    check(RebootCalendar.next(spring,ny,3,0,0,"")==0);
    check(RebootCalendar.next(spring,ny,24,0,127,"")==0);
    check(RebootCalendar.next(spring,ny,3,-1,127,"")==0);
    for(String zone:new String[]{"UTC","America/New_York","Europe/Berlin","Australia/Lord_Howe"}){
      TimeZone z=TimeZone.getTimeZone(zone);
      for(int bit=0;bit<7;bit++){
        long n=RebootCalendar.next(spring,z,3,17,1<<bit,"");
        Calendar c=Calendar.getInstance(z);c.setTimeInMillis(n);
        check(n>spring);check((c.get(Calendar.DAY_OF_WEEK)+5)%7==bit);
        check(c.get(Calendar.HOUR_OF_DAY)==3&&c.get(Calendar.MINUTE)==17);
        check(RebootCalendar.next(n,z,3,17,1<<bit,RebootCalendar.date(n,z))>n);
      }
    }
    System.out.println("PASS calendar DST gap/overlap, consumed days, weekday masks, strict future and invalid inputs");
  }
}'''
with tempfile.TemporaryDirectory(prefix="kitsunebi-reboot-calendar-") as td:
 p=pathlib.Path(td)
 (p/"RebootCalendar.java").write_text("import java.util.*; final class RebootCalendar {\n"+policy+"\n}")
 (p/"RebootCalendarTest.java").write_text(test)
 subprocess.run(["javac","--release","8",str(p/"RebootCalendar.java"),str(p/"RebootCalendarTest.java")],check=True)
 subprocess.run(["java","-Xmx128m","-cp",td,"RebootCalendarTest"],check=True)
