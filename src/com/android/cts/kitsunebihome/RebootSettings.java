package com.android.cts.kitsunebihome;
import android.content.*;
import android.os.Build;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Explicit opt-in; controls appear only after an actual backend capability check. */
final class RebootSettings {
  static final String LABEL="Auto Reboot";
  static void offer(final Context c,final OsdDialog parent,final LinearLayout rows){
    final TextView row=new TextView(c);row.setText(LABEL);row.setTextSize(16);row.setTextColor(0xffffffff);
    row.setPadding(32,24,32,24);row.setFocusable(true);row.setClickable(true);row.setBackground(OsdDialog.focusBg(c));
    row.setOnClickListener(new View.OnClickListener(){public void onClick(View v){parent.childAction(new Runnable(){public void run(){show(c);}});}});
    if(RebootAccess.available(c)!=RebootAccess.NONE){rows.addView(row);return;}
    // A successful UID probe is evidence of root; existence of su alone is not.
    if(!BackendSetup.canStart(c,BackendHandoff.Provider.ROOT))return;
    RebootAccess.probeRoot(c,new RebootAccess.Result(){public void done(boolean ok){
      if(ok&&parent.isShowing()&&row.getParent()==null)rows.addView(row);
    }});
  }
  static boolean use24Hour(Context c){return ClockFormat.timePattern(c,ClockFormat.get(c)).replaceAll("'[^']*'","").indexOf('h')<0;}
  static void show(final Context c){
    if(RebootAccess.available(c)==RebootAccess.NONE)return;
    final android.content.SharedPreferences p=RebootSchedule.prefs(c);
    LinearLayout body=new LinearLayout(c);body.setOrientation(LinearLayout.VERTICAL);
    TextView description=new TextView(c);description.setTextColor(0xffffffff);
    description.setText("Off by default. On selected days a visible 60-second countdown lets you cancel this occurrence with Cancel, B or OK. Screen wake locks from any app postpone it, including visible keep-screen-on video or picture-in-picture. Missing diagnostics also postpone it. Retries last up to three hours and always start a new countdown. Locked screens or unavailable reboot control skip that occurrence.");
    body.addView(description);
    final TextView state=new TextView(c);state.setTextColor(0xffffffff);body.addView(state);
    final Switch enabled=new Switch(c);enabled.setText("Enable Auto Reboot");enabled.setTextColor(0xffffffff);enabled.setChecked(p.getBoolean(RebootSchedule.ENABLED,false));body.addView(enabled);
    final TextView time=new TextView(c);time.setTextSize(20);time.setTextColor(0xffffffff);time.setPadding(24,18,24,18);time.setFocusable(true);time.setClickable(true);time.setBackground(OsdDialog.focusBg(c));body.addView(time);
    final Runnable update=new Runnable(){public void run(){
      Calendar cal=Calendar.getInstance();cal.set(Calendar.HOUR_OF_DAY,p.getInt(RebootSchedule.HOUR,3));cal.set(Calendar.MINUTE,p.getInt(RebootSchedule.MINUTE,0));cal.set(Calendar.SECOND,0);
      time.setText("Time: "+ClockFormat.time(c,cal.getTimeInMillis()));state.setText(RebootSchedule.exact(c)?RebootSchedule.status:"Exact alarm access required");
    }};
    final OsdDialog dialog=new OsdDialog.Builder(c).setTitle(LABEL).setView(body).setPositiveButton("Back",null).create();
    time.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
      dialog.childAction(new Runnable(){public void run(){
        final TimePicker picker=new TimePicker(c);picker.setIs24HourView(use24Hour(c));
        if(Build.VERSION.SDK_INT>=23){picker.setHour(p.getInt(RebootSchedule.HOUR,3));picker.setMinute(p.getInt(RebootSchedule.MINUTE,0));}
        else{picker.setCurrentHour(p.getInt(RebootSchedule.HOUR,3));picker.setCurrentMinute(p.getInt(RebootSchedule.MINUTE,0));}
        final OsdDialog[] child=new OsdDialog[1];
        child[0]=new OsdDialog.Builder(c).setTitle("Reboot time").setView(picker).setPositiveButton("Save",new DialogInterface.OnClickListener(){public void onClick(DialogInterface d,int w){
          int hour=Build.VERSION.SDK_INT>=23?picker.getHour():picker.getCurrentHour(),minute=Build.VERSION.SDK_INT>=23?picker.getMinute():picker.getCurrentMinute();
          if(p.edit().putInt(RebootSchedule.HOUR,hour).putInt(RebootSchedule.MINUTE,minute).commit())RebootSchedule.changed(c);
          update.run();child[0].back();
        }}).setNegativeButton("Cancel",null).show();
      }});
    }});
    final String[] days={"Mon","Tue","Wed","Thu","Fri","Sat","Sun"};
    for(int ix=0;ix<days.length;ix++){
      final int bit=1<<ix;CheckBox day=new CheckBox(c);day.setText(days[ix]);day.setTextColor(0xffffffff);day.setChecked((p.getInt(RebootSchedule.DAYS,127)&bit)!=0);
      day.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener(){public void onCheckedChanged(CompoundButton b,boolean on){
        int mask=p.getInt(RebootSchedule.DAYS,127);if(p.edit().putInt(RebootSchedule.DAYS,on?mask|bit:mask&~bit).commit())RebootSchedule.changed(c);update.run();
      }});body.addView(day);
    }
    enabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener(){public void onCheckedChanged(CompoundButton button,boolean on){
      int access=RebootAccess.available(c);
      if(on&&(!RebootSchedule.exact(c)||access==RebootAccess.NONE||!OsdWindow.available(c))){
        button.setOnCheckedChangeListener(null);button.setChecked(false);button.setOnCheckedChangeListener(this);state.setText(!RebootSchedule.exact(c)?"Exact alarm access required":"Reboot control unavailable");return;
      }
      if(p.edit().putBoolean(RebootSchedule.ENABLED,on).putInt(RebootSchedule.BACKEND,access).commit())RebootSchedule.changed(c);update.run();
    }});
    if(Build.VERSION.SDK_INT>=31){
      TextView allow=new TextView(c);allow.setText("Allow exact alarm timing");allow.setTextColor(0xffffffff);allow.setPadding(24,20,24,20);allow.setFocusable(true);allow.setClickable(true);allow.setBackground(OsdDialog.focusBg(c));body.addView(allow);
      allow.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
        NativeSettings.launch(c,new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+c.getPackageName())));
      }});
    }
    update.run();dialog.show();
  }
}
