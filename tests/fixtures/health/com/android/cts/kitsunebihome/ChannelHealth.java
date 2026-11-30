package com.android.cts.kitsunebihome; import java.util.*;
public class ChannelHealth { public static final List<Object[]> notes=Collections.synchronizedList(new ArrayList<Object[]>());
  public static void noteProbe(android.content.Context c, LiveData.Channel ch, double r, boolean ok){ notes.add(new Object[]{ch,r,ok}); }
  public static void noteOnAir(android.content.Context c, LiveData.Channel ch){ notes.add(new Object[]{ch,"on"}); }
  public static void noteOnAirFail(android.content.Context c, LiveData.Channel ch){ notes.add(new Object[]{ch,"fail"}); } }
