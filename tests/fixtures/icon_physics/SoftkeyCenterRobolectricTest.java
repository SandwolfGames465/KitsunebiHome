package com.android.cts.kitsunebihome;
import android.view.*;
import android.widget.*;
import org.junit.*;
import static org.junit.Assert.*;
/** Real compact strip measurement at RC2200L viewport, independent of label length. */
public class SoftkeyCenterRobolectricTest extends CompactLayoutRobolectricTest {
 void check(String left,String right,int width){
  a.updateHint();assertTrue(a.flip48());
  TextView l=(TextView)a.hint.getChildAt(0),ok=(TextView)a.hint.getChildAt(1),r=(TextView)a.hint.getChildAt(2);
  l.setText(left);r.setText(right);
  a.hint.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(23,View.MeasureSpec.EXACTLY));a.hint.layout(0,0,width,23);
  assertEquals(width/2f,(ok.getLeft()+ok.getRight())/2f,0.5f);
  assertEquals(40,ok.getWidth());assertTrue(Math.abs(l.getWidth()-r.getWidth())<=1);
  assertEquals(1,ok.getLeft()-l.getRight());assertEquals(1,r.getLeft()-ok.getRight());
  assertEquals(width/2f,(l.getRight()+r.getLeft())/2f,0.5f);
  assertEquals(android.text.TextUtils.TruncateAt.END,l.getEllipsize());assertEquals(android.text.TextUtils.TruncateAt.END,r.getEllipsize());
  assertEquals(1,l.getMaxLines());assertEquals(1,r.getMaxLines());assertFalse(ok.isClickable());assertTrue(l.isClickable());assertTrue(r.isClickable());
 }
 @Test public void notificationsAndSettingsAt240(){check("Notifications","Settings",240);}
 @Test public void shortLeftLongRightAt240(){check("TV","Very long Settings label",240);}
 @Test public void longLeftShortRightAt240(){check("An exceptionally long app notification label","Go",240);}
 @Test public void oddViewportRoundingStaysWithinHalfPixel(){check("N","Settings",241);}
}
