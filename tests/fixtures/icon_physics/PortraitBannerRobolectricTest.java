package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.res.Configuration;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE)
public class PortraitBannerRobolectricTest {
  void check(int width, int height, float fontScale) {
    RuntimeEnvironment.setQualifiers("w"+width+"dp-h"+height+"dp-mdpi");
    Configuration cfg=new Configuration(RuntimeEnvironment.getApplication().getResources().getConfiguration());
    cfg.fontScale=fontScale;
    RuntimeEnvironment.getApplication().getResources().updateConfiguration(cfg,
        RuntimeEnvironment.getApplication().getResources().getDisplayMetrics());
    ActivityController<Activity> ctl=Robolectric.buildActivity(Activity.class).setup();
    Activity a=ctl.get();FrameLayout root=new FrameLayout(a);a.setContentView(root);
    PlayerBanner b=new PlayerBanner(a,root);
    b.setLive(true);b.setTouchButtons(true);b.number.setText("204");b.name.setText("MS NOW");
    b.clock.setText("3:12 AM");
    b.programme.setText("The latest breaking news and overnight reporting from around the world");
    b.range.setText("3:00 AM to 4:00 AM");
    b.next.setText("Next: A very long programme title with the latest news and analysis");
    b.status.setText("Acquiring satellite signal");
    final int[] clicks={0};b.infoBtn.setOnClickListener(v -> clicks[0]++);
    root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
    root.layout(0,0,width,height);
    if(width<height) {
      assertTrue(b.narrowPortrait);
      assertTrue("programme text gets almost the entire banner width",b.programme.getWidth()>=width-24);
      assertTrue("range cannot become a letter column",b.range.getWidth()>=width-24);
      assertTrue(b.next.getWidth()>=width-24);
      assertTrue(b.programme.getLayout().getLineCount()<=2);
      assertTrue("usable text line width",b.programme.getLayout().getWidth()>=width-24);
      assertTrue("compact portrait height "+b.view.getHeight(),b.view.getHeight()<height*.65);
      assertNotSame(b.programme.getParent(),b.stationBox.getParent());
    } else {
      assertFalse(b.narrowPortrait);
      assertSame(b.programme.getParent().getParent(),b.stationBox.getParent());
      assertEquals(b.dp(255),b.stationBox.getWidth());
    }
    assertEquals(View.VISIBLE,b.infoBtn.getVisibility());assertTrue(b.infoBtn.getWidth()>0);
    assertTrue(b.infoBtn.performClick());assertEquals(1,clicks[0]);
    assertEquals("SAT over IP",b.format.getContentDescription());
    assertTrue(b.formatSlot.getRight()<=((View)b.formatSlot.getParent()).getWidth());
    assertTrue(b.infoBtn.getRight()<=((View)b.infoBtn.getParent()).getWidth());
    b.setTouchButtons(false);assertEquals(View.GONE,b.infoBtn.getVisibility());
    ctl.pause().stop().destroy();
  }
  @Test public void portrait320(){check(320,712,1f);}
  @Test public void screenshotPhone360(){check(360,800,1f);}
  @Test public void accessibility320(){check(320,712,1.5f);}
  @Test public void landscapeUnchanged(){check(800,360,1f);}
  @Test public void tvUnchanged(){check(1280,720,1f);}
}
