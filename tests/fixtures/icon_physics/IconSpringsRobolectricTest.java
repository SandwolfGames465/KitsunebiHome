package com.android.cts.kitsunebihome;
import android.view.*;
import androidx.dynamicanimation.animation.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk={21,28},manifest=Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class IconSpringsRobolectricTest {
  @After public void clearAnimationHandler() throws Exception {
    // These tests drive frames directly, then cancel the real springs. AndroidX
    // leaves null callback entries until its next scheduled frame. Robolectric
    // clears that queued frame but retains this dependency's thread-local;
    // later API-28 tests cannot start their first frame with a nonempty list.
    // Isolate only test state, after each test has cleared its springs.
    java.lang.reflect.Field f=AnimationHandler.class.getDeclaredField("sAnimatorHandler");f.setAccessible(true);((ThreadLocal<?>)f.get(null)).remove();
  }

  @Test public void retargetUsesActualSpringAndKeepsNoDropCallback(){
    View v=new View(RuntimeEnvironment.getApplication());IconSprings s=new IconSprings();s.rebase(v,50,25);IconSprings.Pair pair=s.pair(v);
    assertTrue(pair.x.isRunning());assertEquals(.75f,pair.x.getSpring().getDampingRatio(),.001f);assertEquals(0,pair.x.getSpring().getFinalPosition(),.001f);
    // Public frame callback drives the actual dependency, not a fake spring.
    long now=android.os.SystemClock.uptimeMillis();
    pair.x.doAnimationFrame(now);pair.y.doAnimationFrame(now);
    pair.x.doAnimationFrame(now+16);pair.y.doAnimationFrame(now+16);
    float before=v.getTranslationX();
    s.follow(v,140,90);
    assertEquals(0,pair.x.getSpring().getFinalPosition(),.001f); // pending while running
    pair.x.doAnimationFrame(now+32);pair.y.doAnimationFrame(now+32);
    assertEquals(140,pair.x.getSpring().getFinalPosition(),.001f);
    assertEquals(90,pair.y.getSpring().getFinalPosition(),.001f);
    assertNotEquals(before,v.getTranslationX(),.0001f);
    assertNull(pair.drop);
    for(int frame=3;frame<120&&(pair.x.isRunning()||pair.y.isRunning());frame++){
      if(pair.x.isRunning())pair.x.doAnimationFrame(now+16L*frame);
      if(pair.y.isRunning())pair.y.doAnimationFrame(now+16L*frame);
    }
    assertFalse(pair.x.isRunning());assertFalse(pair.y.isRunning());
    assertEquals(140,v.getTranslationX(),.001f);assertEquals(90,v.getTranslationY(),.001f);
    s.clear();assertFalse(pair.x.isRunning());assertEquals(0,v.getTranslationX(),.001f);
  }
  @Test public void oneShotListenerDetachesBothAxesBeforeInvokingCompletion(){
    IconSprings s=new IconSprings();View v=new View(RuntimeEnvironment.getApplication());int[] calls={0};s.drop(v,10,20,40,50,()->calls[0]++);IconSprings.Pair p=s.pair(v);IconSprings.Drop d=p.drop;
    d.onAnimationEnd(p.x,false,10,0);assertNotNull(p.drop);d.onAnimationEnd(p.y,false,20,0);assertNull(p.drop);assertEquals(1,calls[0]);d.onAnimationEnd(p.y,false,20,0);assertEquals(1,calls[0]);s.clear();
  }
  @Test public void canceledDropCannotFinishAReplacementSession(){
    IconSprings s=new IconSprings();View v=new View(RuntimeEnvironment.getApplication());int[] old={0},fresh={0};s.drop(v,10,20,0,0,()->old[0]++);IconSprings.Pair p=s.pair(v);IconSprings.Drop stale=p.drop;
    s.drop(v,40,50,0,0,()->fresh[0]++);IconSprings.Drop current=p.drop;
    stale.onAnimationEnd(p.x,false,10,0);stale.onAnimationEnd(p.y,false,20,0);assertEquals(0,old[0]);assertSame(current,p.drop);
    current.onAnimationEnd(p.x,false,40,0);current.onAnimationEnd(p.y,false,50,0);assertEquals(1,fresh[0]);s.clear();
  }
  @Test public void rebaseAndResetDetachCanceledCompletion(){
    IconSprings s=new IconSprings();View v=new View(RuntimeEnvironment.getApplication());int[] calls={0};s.drop(v,30,40,0,0,()->calls[0]++);IconSprings.Pair p=s.pair(v);IconSprings.Drop stale=p.drop;
    s.rebase(v,5,10);assertNull(p.drop);stale.onAnimationEnd(p.x,true,0,0);assertEquals(0,calls[0]);s.reset(v);assertTrue(s.cells.isEmpty());assertFalse(p.x.isRunning());
  }
  @Test public void cancellationEventOnEitherAxisDetachesPair(){
    IconSprings s=new IconSprings();View v=new View(RuntimeEnvironment.getApplication());int[] calls={0};s.drop(v,10,20,0,0,()->calls[0]++);IconSprings.Pair p=s.pair(v);IconSprings.Drop d=p.drop;d.onAnimationEnd(p.y,true,0,0);assertNull(p.drop);d.onAnimationEnd(p.x,false,10,0);assertEquals(0,calls[0]);s.clear();
  }
  @Test public void repeatedDropsDoNotRetainOldCompletionObjects(){
    IconSprings s=new IconSprings();View v=new View(RuntimeEnvironment.getApplication());int[] calls={0};
    for(int n=0;n<100;n++){s.drop(v,20,30,0,0,()->calls[0]++);IconSprings.Pair p=s.pair(v);IconSprings.Drop d=p.drop;d.onAnimationEnd(p.x,false,20,0);d.onAnimationEnd(p.y,false,30,0);assertNull(p.drop);}
    assertEquals(100,calls[0]);s.clear();
  }
}
