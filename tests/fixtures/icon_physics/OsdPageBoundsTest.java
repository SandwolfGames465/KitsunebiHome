package com.android.cts.kitsunebihome;

import android.content.Context;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Control Panel sub pages (Permissions, Remote buttons) must stay inside the window width at every size. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=30,manifest=Config.NONE,qualifiers="w1356dp-h847dp-land-mdpi")
public class OsdPageBoundsTest {
  void check(int widthPx){
    Context c=RuntimeEnvironment.getApplication();
    TextView t=new TextView(c);t.setText("Permissions and a really long label that must wrap instead of being cut off on either side of the panel");
    View root=OsdDialog.page(c,t,560);
    root.measure(View.MeasureSpec.makeMeasureSpec(widthPx,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY));
    root.layout(0,0,widthPx,800);
    View panel=((ViewGroup)root).getChildAt(0);
    assertTrue("left "+panel.getLeft(),panel.getLeft()>=0);assertTrue("right "+panel.getRight(),panel.getRight()<=widthPx);
    assertEquals("centered",panel.getLeft(),widthPx-panel.getRight());
    assertTrue(panel.getWidth()<=560);
  }
  @Test public void wideTablet(){check(1356);}
  @Test public void narrowerThanPanel(){check(440);check(320);check(240);}
}
