package com.android.cts.kitsunebihome;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

/** Real Skia canvas and real page hierarchy; does not emulate Samsung's window compositor. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=30,manifest=Config.NONE,qualifiers="w360dp-h640dp-port-mdpi",shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PagerDrawingRobolectricTest {
  MainActivity a;ActivityController<MainActivity> c;long down;
  @Before public void before() throws Exception {
    Context app=RuntimeEnvironment.getApplication();ShadowSettings.setCanDrawOverlays(true);
    app.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true).putString("homeApps","")
      .putString("dock",",,,,").putBoolean("dataHidden",false).putBoolean("tabsCustomized",true)
      .putString("tabs","home,apps,games,files,books").commit();
    new UpdaterStore(app).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    c=Robolectric.buildActivity(MainActivity.class).setup().visible();a=c.get();layout();
  }
  @After public void after(){if(c!=null)c.pause().stop().destroy();if(a!=null)a.h.removeCallbacksAndMessages(null);}
  void layout(){View v=a.getWindow().getDecorView();v.measure(View.MeasureSpec.makeMeasureSpec(360,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(640,View.MeasureSpec.EXACTLY));v.layout(0,0,360,640);}
  void touch(int action,float x){long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)down=now;MotionEvent e=MotionEvent.obtain(down,now,action,x,100,0);a.pager.dispatchTouchEvent(e);e.recycle();}
  void moveLeft(){touch(MotionEvent.ACTION_DOWN,300);touch(MotionEvent.ACTION_MOVE,240);touch(MotionEvent.ACTION_MOVE,140);layout();}
  void assertSingle(){assertEquals(1,a.pager.getChildCount());assertSame(a.page.view,a.pager.getChildAt(0));assertEquals(0,a.page.view.getTranslationX(),0);assertNull(a.pager.incoming());assertEquals(View.VISIBLE,a.root.getVisibility());assertEquals(1,a.root.getAlpha(),0);assertEquals(1,a.root.getScaleX(),0);assertEquals(1,a.root.getScaleY(),0);}
  @Test public void everyPagePairDrawsInSeparateTranslatedClips(){
    int[] colors={Color.RED,Color.BLUE};
    String[] pages={"home","apps","games","files"};
    for(String id:pages){
      a.select(id);layout();moveLeft();PageRecord incoming=a.pager.incoming();assertNotNull(incoming);
      a.page.view.setBackgroundColor(colors[0]);incoming.view.setBackgroundColor(colors[1]);
      // A test-only marker overflows both roots. Correct clipping must keep each inside its page.
      android.graphics.drawable.Drawable marker=new android.graphics.drawable.Drawable(){
        public void draw(Canvas canvas){Paint p=new Paint();p.setColor(Color.MAGENTA);canvas.drawRect(-720,120,720,130,p);}
        public void setAlpha(int alpha){}public void setColorFilter(ColorFilter filter){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
      };
      incoming.view.getOverlay().add(marker);
      Bitmap bitmap=Bitmap.createBitmap(a.pager.getWidth(),a.pager.getHeight(),Bitmap.Config.ARGB_8888);
      try{
        a.pager.draw(new Canvas(bitmap));
        float edge=incoming.view.getX();assertTrue(edge>20&&edge<a.pager.getWidth()-20);
        assertEquals("incoming overlay must not escape its translated left edge on "+id,Color.RED,bitmap.getPixel(Math.round(edge)-10,125));
        assertEquals("incoming overlay must draw inside its own page on "+id,Color.MAGENTA,bitmap.getPixel(Math.round(edge)+10,125));
      }finally{bitmap.recycle();incoming.view.getOverlay().remove(marker);}
      touch(MotionEvent.ACTION_CANCEL,140);a.pager.settleNow();layout();assertSingle();
    }
  }
  @Test public void interruptedSettlesAndTabTapsNeverLeaveAnOldDrawnPage(){
    LinearLayout root=a.root;View window=a.getWindow().getDecorView();
    for(int n=0;n<5;n++){
      a.select("home");layout();moveLeft();touch(MotionEvent.ACTION_UP,140);
      // Interrupt the running settle using an actual next DOWN, then reverse it.
      touch(MotionEvent.ACTION_DOWN,40);touch(MotionEvent.ACTION_MOVE,100);touch(MotionEvent.ACTION_MOVE,320);layout();
      a.select("files");layout();assertSingle();
      for(String id:new String[]{"books","files","games","apps","home"}){a.select(id);layout();assertSingle();}
      assertSame(root,a.root);assertSame(window,a.getWindow().getDecorView());
    }
  }
  @Test public void homeIntentResumeAndSameTabNeverReplaceOrScaleRoot(){
    LinearLayout root=a.root;View layer=(View)root.getParent();PageRecord home=a.page;
    for(int n=0;n<3;n++){
      a.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
      c.pause().resume();layout();assertSingle();assertSame(root,a.root);assertSame(layer,a.root.getParent());assertSame(home,a.page);
    }
  }
  @Test public void tappingActiveHomeTabKeepsItsWidgetAndCancelsAnOutgoingDrag(){
    LinearLayout root=a.root;PageRecord home=a.page;TextView data=a.dataTv;
    data.setText("already sampled");Runnable tick=home.dataTick;
    a.tabRow.getChildAt(a.tabs.indexOf("home")).performClick();layout();
    assertSame(home,a.page);assertSame(data,a.dataTv);assertSame(tick,home.dataTick);
    assertEquals("already sampled",data.getText().toString());assertSame(root,a.root);
    moveLeft();assertNotNull(a.pager.incoming());
    a.tabRow.getChildAt(a.tabs.indexOf("home")).performClick();layout();assertSingle();
    assertSame(home,a.page);assertSame(data,a.dataTv);
  }

}
