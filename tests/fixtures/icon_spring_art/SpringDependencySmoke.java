package com.android.cts.kitsunebihome;

import android.content.Context;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** No Activity or installation. Dependency code comes only from production DEX. */
public final class SpringDependencySmoke {
  private static int checks;
  private static void check(boolean ok, String what) {
    if (!ok) throw new AssertionError(what);
    checks++;
  }
  private static void near(float value, float expected, String what) {
    check(Math.abs(value - expected) < .01f, what + " actual=" + value);
  }
  private static void exercise(View view, FloatPropertyCompat<View> property, float target) {
    final int[] updates = {0}, ended = {0}, canceled = {0};
    SpringAnimation spring = new SpringAnimation(view, property, target);
    spring.setSpring(new SpringForce(target).setDampingRatio(.75f).setStiffness(420f));
    spring.addUpdateListener(new DynamicAnimation.OnAnimationUpdateListener() {
      @Override public void onAnimationUpdate(DynamicAnimation a, float value, float velocity) {
        check(!Float.isNaN(value) && !Float.isInfinite(value), "finite update");
        updates[0]++;
      }
    });
    spring.addEndListener(new DynamicAnimation.OnAnimationEndListener() {
      @Override public void onAnimationEnd(DynamicAnimation a, boolean cancel, float value, float velocity) {
        if (cancel) canceled[0]++; else ended[0]++;
      }
    });
    float initial = property.getValue(view);
    spring.setStartVelocity(80f);
    spring.start(); // Actual AnimationHandler/Choreographer API21 linkage.
    check(spring.isRunning(), "spring started");
    long time = Math.max(1L, SystemClock.uptimeMillis());
    spring.doAnimationFrame(time);
    spring.doAnimationFrame(time += 16L);
    spring.doAnimationFrame(time += 16L);
    check(Math.abs(property.getValue(view) - initial) > .0001f, "real View property updated");
    check(updates[0] >= 3, "real update listener invoked");
    // Running retarget is deliberately pending until the next public frame callback.
    float replacement = target + 6f;
    spring.animateToFinalPosition(replacement);
    spring.doAnimationFrame(time += 16L);
    near(spring.getSpring().getFinalPosition(), replacement, "running target consumed");
    for (int frame = 0; frame < 600 && spring.isRunning(); frame++) {
      spring.doAnimationFrame(time += 16L);
    }
    check(!spring.isRunning(), "spring converged");
    near(property.getValue(view), replacement, "View reached target");
    check(ended[0] == 1 && canceled[0] == 0, "one real completion");
    spring.animateToFinalPosition(replacement + 12f);
    check(spring.isRunning(), "spring restarted");
    spring.cancel();
    check(!spring.isRunning() && canceled[0] == 1, "actual cancellation");
  }

  private static void holder() {
    FloatValueHolder value = new FloatValueHolder(8f);
    SpringForce force = new SpringForce(64f).setDampingRatio(.75f).setStiffness(420f);
    near(force.getFinalPosition(), 64f, "real SpringForce");
    SpringAnimation spring = new SpringAnimation(value).setSpring(force);
    final int[] updates = {0};
    spring.addUpdateListener(new DynamicAnimation.OnAnimationUpdateListener() {
      @Override public void onAnimationUpdate(DynamicAnimation a, float value, float velocity) {
        updates[0]++;
      }
    });
    spring.start();
    check(spring.isRunning(), "FloatValueHolder animation started");
    long time = Math.max(1L, SystemClock.uptimeMillis());
    for (int frame = 0; frame < 600 && spring.isRunning(); frame++) {
      spring.doAnimationFrame(time + 16L * frame);
    }
    check(updates[0] > 2 && !spring.isRunning(), "FloatValueHolder frames and convergence");
    near(value.getValue(), 64f, "FloatValueHolder reached real target");
  }

  public static void main(String[] args) {
    try {
      check(Build.VERSION.SDK_INT == 21, "requires actual Android API21");
      if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
      check(Looper.myLooper() == Looper.getMainLooper(), "actual main-thread Looper");
      holder();
      // Harness-only framework bootstrap. The tested View and Spring APIs below are public.
      Class<?> threadClass = Class.forName("android.app.ActivityThread");
      java.lang.reflect.Method systemMain = threadClass.getDeclaredMethod("systemMain");
      systemMain.setAccessible(true);
      Object thread = systemMain.invoke(null);
      java.lang.reflect.Method systemContext = threadClass.getDeclaredMethod("getSystemContext");
      systemContext.setAccessible(true);
      Context context = (Context) systemContext.invoke(thread);
      View view = new View(context);
      check(view.getContext() == context, "public View(Context) constructed on ART21");
      Class.forName("androidx.collection.SimpleArrayMap");
      Class.forName("androidx.core.view.ViewCompat");
      Class.forName("org.jspecify.annotations.NullMarked");
      check(true, "production transitive dependencies linked");
      exercise(view, DynamicAnimation.TRANSLATION_X, 120f);
      exercise(view, DynamicAnimation.TRANSLATION_Y, 90f);
      exercise(view, DynamicAnimation.SCALE_X, 1.09f);
      exercise(view, DynamicAnimation.SCALE_Y, 1.09f);
      exercise(view, DynamicAnimation.TRANSLATION_Z, 12f);
      System.out.println("PASS API21_ART_SPRING checks=" + checks + " vm=" +
          System.getProperty("java.vm.name") + " sdk=" + Build.VERSION.SDK_INT);
      System.exit(0);
    } catch (Throwable failure) {
      failure.printStackTrace(System.err);
      System.exit(1);
    }
  }
}
