package com.android.cts.kitsunebihome;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.util.*;
import java.text.SimpleDateFormat;

/** Full production Activity/windows and guide/player views. In-process IPC simulation, not device proof. */
@Config(sdk={28,34},manifest=Config.NONE,qualifiers="w960dp-h540dp-land-xhdpi",shadows={StorageManagerShadow.class,SharedClockTest.DatePatterns.class})
public class SharedClockTest extends StatusIpRobolectricTest {
  // API28 Robolectric leaves the native best-pattern bridge as the raw skeleton.
  // ICU4J is the same algorithm family, supplying that platform boundary only.
  @Implements(android.text.format.DateFormat.class)
  public static class DatePatterns {
    @Implementation protected static String getBestDateTimePattern(Locale locale,String skeleton){
      return com.ibm.icu.text.DateTimePatternGenerator.getInstance(locale).getBestPattern(skeleton);
    }
  }
  TimeZone oldZone; Locale oldLocale;
  @Before public void clockBefore(){oldZone=TimeZone.getDefault();oldLocale=Locale.getDefault();TimeZone.setDefault(TimeZone.getTimeZone("UTC"));Locale.setDefault(Locale.US);}
  @After public void clockAfter(){TimeZone.setDefault(oldZone);Locale.setDefault(oldLocale);LiveData.progs.clear();}
  long sample(){Calendar cal=Calendar.getInstance(TimeZone.getTimeZone("UTC"),Locale.US);cal.clear();cal.set(2026,Calendar.NOVEMBER,30,10,57,23);return cal.getTimeInMillis();}
  String fmt(String p,Locale l,long when){return new SimpleDateFormat(p,l).format(new Date(when));}
  void choose(int n){assertTrue(ClockFormat.set(a,n));drain();a.statusIp.refresh();}
  @Test public void everyFiniteOptionAndIpPrefixUsesSelectedStyle(){
    setup(true);long when=sample();
    String[] patterns={null,"d MMMM yyyy HHmm 'hrs'","yyyy-MM-dd HH:mm","EEE, MMM d h:mm a","dd/MM/yyyy HH:mm",null,null,null,"d MMMM yyyy HHmmss 'hrs'","yyyy-MM-dd HH:mm:ss","EEE, MMM d h:mm:ss a","dd/MM/yyyy HH:mm:ss",null,null,null};
    for(int n=0;n<ClockFormat.LABELS.length;n++){
      choose(n);String full=ClockFormat.full(a,when);assertFalse(full.isEmpty());
      if(patterns[n]!=null)assertEquals(ClockFormat.LABELS[n],fmt(patterns[n],Locale.US,when),full);
      else {
        Locale locale=ClockFormat.locale(a);
        String time=android.text.format.DateFormat.getBestDateTimePattern(locale,
            android.text.format.DateFormat.is24HourFormat(a)?(ClockFormat.seconds(n)?"Hms":"Hm"):(ClockFormat.seconds(n)?"hms":"hm"));
        String date=android.text.format.DateFormat.getBestDateTimePattern(locale,n>=13?"yMMMMEEEEd":"yMMMMd");
        String expected=n==5 || n==12?time:n==6?date:date+" "+time;
        assertEquals(ClockFormat.LABELS[n],fmt(expected,locale,when),full);
      }
      String address=cm.getLinkProperties(wifi).getLinkAddresses().get(0).getAddress().getHostAddress();
      assertEquals("IP: "+address+" - "+full,ClockFormat.strip(a,when,address));assertEquals(full,ClockFormat.strip(a,when,""));
      assertEquals(full,ClockFormat.strip(a,when,null));
      String time=ClockFormat.time(a,when);assertFalse(time.isEmpty());
      if(n==6)assertEquals(ClockFormat.time(a,when),ClockFormat.timeFormatter(a).format(new Date(when)));
      assertEquals(ClockFormat.seconds(n)?1000:60000,ClockFormat.delay(a,when-23000));
    }
  }
  @Test public void systemFollowsClockSettingAndLocaleAndDateOnlyKeepsProgramTime(){
    setup(true);choose(0);long when=sample();
    android.provider.Settings.System.putString(a.getContentResolver(),android.provider.Settings.System.TIME_12_24,"12");drain();
    assertEquals(fmt(android.text.format.DateFormat.getBestDateTimePattern(ClockFormat.locale(a),"hm"),ClockFormat.locale(a),when),ClockFormat.time(a,when));
    String twelve=ClockFormat.time(a,when);
    android.provider.Settings.System.putString(a.getContentResolver(),android.provider.Settings.System.TIME_12_24,"24");drain();
    assertEquals(fmt(android.text.format.DateFormat.getBestDateTimePattern(ClockFormat.locale(a),"Hm"),ClockFormat.locale(a),when),ClockFormat.time(a,when));assertNotEquals(twelve,ClockFormat.time(a,when));
    android.content.res.Configuration cfg=new android.content.res.Configuration(a.getResources().getConfiguration());cfg.setLocale(Locale.FRANCE);
    Context french=a.createConfigurationContext(cfg);String date=android.text.format.DateFormat.getBestDateTimePattern(Locale.FRANCE,"yMMMMd");
    assertEquals(fmt(date+" "+ClockFormat.timePattern(french,0),Locale.FRANCE,when),ClockFormat.full(french,when));
    choose(1);assertEquals(fmt("d MMMM yyyy HHmm 'hrs'",Locale.US,when),ClockFormat.full(french,when));
    choose(6);assertFalse(ClockFormat.time(a,when).isEmpty());assertFalse(ClockFormat.full(a,when).contains(":"));
  }
  @Test public void minuteDateTimezoneAndSecondsTicksCannotResurrectHiddenStrip(){
    setup(true);choose(1);label().setText("waiting for minute tick");
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(1));
    assertEquals(ClockFormat.full(a,System.currentTimeMillis()),label().getText().toString());
    choose(8);label().setText("waiting for second tick");Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
    assertEquals(ClockFormat.full(a,System.currentTimeMillis()),label().getText().toString());
    TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Auckland"));a.sendBroadcast(new Intent(Intent.ACTION_TIMEZONE_CHANGED));drain();
    assertEquals(ClockFormat.full(a,System.currentTimeMillis()),label().getText().toString());
    a.hint.setVisibility(View.GONE);a.statusIp.refresh();assertEquals(View.GONE,label().getVisibility());
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));assertEquals(View.GONE,a.hint.getVisibility());assertEquals(View.GONE,label().getVisibility());
    controller.pause();assertNull(a.statusIp.events);assertFalse(a.statusIp.started);
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(2));assertEquals(View.GONE,label().getVisibility());
  }
  @Test public void fixedMidnightMinuteAndTimezoneRollover(){
    setup(true);choose(1);
    Calendar c=Calendar.getInstance(TimeZone.getTimeZone("UTC"),Locale.US);c.clear();c.set(2026,11,31,23,59,59);
    long when=c.getTimeInMillis();assertNotEquals(ClockFormat.full(a,when),ClockFormat.full(a,when+1000));
    assertEquals(fmt("d MMMM yyyy HHmm 'hrs'",Locale.US,when+1000),ClockFormat.full(a,when+1000));
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
    assertEquals(fmt("d MMMM yyyy HHmm 'hrs'",Locale.US,when),ClockFormat.full(a,when));
  }
  @Test public void actualGeneralChoicePersistsWithoutAppActivity(){
    setup(true);LauncherControls.general(a);OsdDialog menu=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
    View choice=find(menu.getWindow().getDecorView(),"Clock format:");assertNotNull(choice);choice.performClick();
    OsdDialog modes=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);View military=find(modes.getWindow().getDecorView(),"Military");assertNotNull(military);military.performClick();drain();
    assertEquals(1,ClockFormat.get(a));assertNull(Shadows.shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity());
  }
  @Test public void phoneHasNoClockOrClockSetting(){
    setup(false);choose(8);assertEquals(View.GONE,label().getVisibility());assertNull(a.statusIp.events);
    LauncherControls.general(a);OsdDialog menu=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);
    assertNull(find(menu.getWindow().getDecorView(),"Clock format:"));
  }
  @Test public void mountedGuideUpdatesObserverBroadcastAndFormatWithoutFocusChange(){
    setup(true);choose(0);
    android.provider.Settings.System.putString(a.getContentResolver(),android.provider.Settings.System.TIME_12_24,"24");drain();a.reloadFromPrefs();drain();
    LiveData.Channel ch=new LiveData.Channel();ch.id="mounted-clock";ch.name="Mounted";ch.number="101";ch.url="http://example.invalid/live";ch.logo="";
    long now=System.currentTimeMillis();LiveData.Prog current=new LiveData.Prog();current.start=now-60000;current.stop=now+600000;current.title="Now";
    LiveData.Prog next=new LiveData.Prog();next.start=current.stop;next.stop=next.start+3600000;next.title="Next";
    LiveData.progs.put(ch.id,Arrays.asList(current,next));
    final PageRecord record=new PageRecord("livetv",1);record.active=true;
    final View guideRoot=LiveGuide.grid(a,record,new Runnable[]{new Runnable(){public void run(){}}},Arrays.asList(ch));
    final GuidePager guide=record.guidePager;
    a.content.removeAllViews();a.content.addView(guideRoot,new LinearLayout.LayoutParams(-1,-1));layout();drain();assertTrue(guide.isAttachedToWindow());
    View focus=guide.holder(0).channel;focus.setFocusableInTouchMode(true);assertTrue(focus.requestFocus());
    long slot=GuideTimeline.floorSlot(now);
    TextView header=(TextView)find(guide,ClockFormat.time(a,slot));assertNotNull(header);
    for(int event=0;event<4;event++){
      String previous=header.getText().toString();
      if(event==0)android.provider.Settings.System.putString(a.getContentResolver(),android.provider.Settings.System.TIME_12_24,"12");
      if(event==1){TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));a.sendBroadcast(new Intent(Intent.ACTION_TIMEZONE_CHANGED));}
      if(event==2){
        android.content.res.Configuration cfg=new android.content.res.Configuration(a.getResources().getConfiguration());cfg.setLocale(Locale.CHINA);
        a.getResources().updateConfiguration(cfg,a.getResources().getDisplayMetrics());a.sendBroadcast(new Intent(Intent.ACTION_LOCALE_CHANGED));
      }
      if(event==3)assertTrue(ClockFormat.set(a,1));
      drain();assertEquals(ClockFormat.time(a,slot),header.getText().toString());assertNotEquals(previous,header.getText().toString());
      assertSame("text refresh must not rebuild mounted guide",a.content,guideRoot.getParent());assertSame("focus event "+event,focus,guide.findFocus());
      focus.performClick();Intent tune=Shadows.shadowOf(a).getNextStartedActivity();assertNotNull(tune);
      assertTrue(tune.getStringArrayExtra("subs")[0].contains(ClockFormat.time(a,next.start)));assertTrue(focus.requestFocus());
    }
    a.content.removeView(guideRoot);
  }
  @Test public void visibleBannerSecondsTickWithCornerOffKeepsTuneAndManualHideDeadlines(){
    setup(true);choose(8);
    PlayerActivity player=Robolectric.buildActivity(PlayerActivity.class).get();
    FrameLayout root=new FrameLayout(player);player.setContentView(root);player.live=true;player.active=true;player.pendingTune=false;
    LiveData.Channel ch=new LiveData.Channel();ch.id="seconds-clock";ch.name="Seconds";ch.logo="";ch.url="";
    player.channels=new LiveData.Channel[]{ch};player.numbers=new String[]{"101"};player.titles=new String[]{ch.name};player.uris=new String[]{""};
    player.banner=new PlayerBanner(player,root);player.cornerClock=new LiveClock(player,root);
    assertEquals(0,player.cornerClock.corner);
    try{
      player.showInfo();player.hasDisplayedFrame=true;player.announceLiveStart(SystemClock.elapsedRealtime());
      player.h.post(player.tick);drain();player.banner.clock.setText("waiting for player second tick");
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1000));
      assertEquals(ClockFormat.time(player,System.currentTimeMillis()),player.banner.clock.getText().toString());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(535));assertEquals(View.VISIBLE,player.banner.view.getVisibility());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1));assertEquals(View.GONE,player.banner.view.getVisibility());
      player.onKeyDown(KeyEvent.KEYCODE_INFO,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_INFO));
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(3999));assertEquals(View.VISIBLE,player.banner.view.getVisibility());
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1));assertEquals(View.GONE,player.banner.view.getVisibility());
    }finally{player.h.removeCallbacksAndMessages(null);player.cornerClock.detach();}
  }
  @Test public void actualGuideBannerNextCornerAndFreshPlayerReadShareEveryTimeStyle(){
    setup(true);
    PlayerActivity player=Robolectric.buildActivity(PlayerActivity.class).get();
    FrameLayout root=new FrameLayout(player);player.setContentView(root);PlayerBanner banner=new PlayerBanner(player,root);
    player.getSharedPreferences("k",0).edit().putInt(LiveClock.PREF,2).commit();
    LiveClock corner=new LiveClock(player,root);player.cornerClock=corner;player.banner=banner;
    LiveData.Channel ch=new LiveData.Channel();ch.id="clock-test";ch.name="Clock";ch.url="";ch.logo="";
    long now=System.currentTimeMillis();LiveData.Prog first=new LiveData.Prog();first.start=now-60000;first.stop=now+60000;first.title="Now";
    LiveData.Prog next=new LiveData.Prog();next.start=first.stop;next.stop=next.start+3600000;next.title="Later";
    LiveData.progs.put(ch.id,Arrays.asList(first,next));
    try{
      for(int n=0;n<ClockFormat.LABELS.length;n++){
        choose(n);
        // A stale per-process SharedPreferences snapshot cannot override the file.
        player.getSharedPreferences("k",0).edit().putInt(ClockFormat.KEY,-1).commit();
        assertEquals(n,ClockFormat.get(player));
        banner.update(ch,"101",ch.name,"",true);corner.refresh();
        assertEquals(ClockFormat.time(player,System.currentTimeMillis()),banner.clock.getText().toString());
        assertEquals(ClockFormat.time(player,first.start)+" to "+ClockFormat.time(player,first.stop),banner.range.getText().toString());
        assertTrue(banner.next.getText().toString().contains(ClockFormat.time(player,next.start)));
        assertTrue(LiveData.nowNextText(player,ch.id).contains(ClockFormat.time(player,next.start)));
        corner.start();assertEquals(ClockFormat.time(player,System.currentTimeMillis()),corner.clock.getText().toString());
        View guide=LiveGuide.grid(a,new PageRecord("live",1),new Runnable[]{new Runnable(){public void run(){}}},Collections.<LiveData.Channel>emptyList());
        a.content.removeAllViews();a.content.addView(guide,new LinearLayout.LayoutParams(-1,-1));layout();drain();
        assertNotNull("guide header "+n,find(guide,ClockFormat.time(a,GuideTimeline.floorSlot(System.currentTimeMillis()))));
      }
      player.onResume();assertTrue(corner.started);player.onPause();assertFalse(corner.started);assertNull(corner.events);
    }finally{corner.detach();}
  }
}
