package com.android.cts.kitsunebihome;
import android.app.Activity; import android.content.pm.ApplicationInfo; import android.view.*; import android.widget.*;
public class MainActivity extends Activity { LinearLayout dockRow1; int dp(int n){return n;} View cell(ApplicationInfo a,int n,boolean b){ LinearLayout l=new LinearLayout(this); l.setOrientation(1); l.addView(new ImageView(this)); TextView t=new TextView(this); t.setText(a.packageName); l.addView(t); l.setMinimumHeight(80); l.setFocusable(true); return l;} void launch(String p){} void favMenu(ApplicationInfo a){} }
