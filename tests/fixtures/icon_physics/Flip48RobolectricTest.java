package com.android.cts.kitsunebihome;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import org.junit.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Flip48RobolectricTest extends CompactLayoutRobolectricTest {
  void layout(View v,int width,int height) {
    v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
    v.layout(0,0,width,height);
  }
  @Test public void portraitAppsHas18PixelTabs261PixelGridAndFull23PixelRibbon() {
    a.select("apps");
    // Model the approved app viewport after the 18px status inset, with no navigation inset.
    a.root.setPadding(0,0,0,0); layout(a.root,240,302);
    assertEquals(18,a.tabRow.getHeight()); assertEquals(23,a.hint.getHeight());
    assertEquals(18,a.content.getTop()); assertEquals(261,a.content.getHeight());
    assertEquals(3,a.hint.getChildCount());
    for(int i=0;i<3;i++) {
      TextView v=(TextView)a.hint.getChildAt(i);assertEquals(14f,v.getTextSize(),0f);
      assertEquals(23,v.getHeight());assertFalse(v.isFocusable());
      assertNotNull(v.getLayout());assertEquals(0,v.getLayout().getEllipsisCount(0));
    }
    assertNull(find(a.content,"Get More Apps"));assertNull(find(a.content,"Order: Alphabetical"));
    Bitmap b=Bitmap.createBitmap(240,302,Bitmap.Config.ARGB_8888);a.root.draw(new Canvas(b));b.recycle();
  }
  @Test public void nineSlotsHave87PixelRowsAnd48PixelIconsWithTwoLines() {
    RecyclerView rv=(RecyclerView)AppsGrid.build(a,new java.util.ArrayList<>(),3);layout(rv,240,261);
    IconGrid grid=null; for(IconSurface s:a.page.iconSurfaces) if(s instanceof IconGrid && ((IconGrid)s).rv==rv) grid=(IconGrid)s;
    assertNotNull(grid);
    for(int i=0;i<9;i++) {
      IconGrid.Holder holder=grid.adapter.onCreateViewHolder(rv,0);layout(holder.itemView,76,87);
      LinearLayout cell=(LinearLayout)a.cell(a.getApplicationInfo(),0);a.styleTabletCell(cell,true);layout(cell,76,87);
      assertEquals(87,holder.itemView.getMeasuredHeight());assertEquals(48,cell.getChildAt(0).getWidth());
      TextView label=(TextView)cell.getChildAt(1);label.setText("DMClientUpdate");layout(cell,76,87);
      assertEquals(2,label.getMaxLines());assertEquals(26,label.getHeight());assertEquals(11f,label.getTextSize(),0f);
      assertTrue(label.getLineCount()<=2);assertTrue(label.getBottom()<=87);
    }
  }
  @Test public void movedActionsExistOnceOnlyAndKeepOriginalDialogs() {
    int more=0,order=0;
    for(LauncherControls.MenuEntry e:LauncherControls.kitsunebiModel(a)) {
      if("getMoreApps".equals(e.section))more++;if("appsOrder".equals(e.section))order++;
    }
    assertEquals(1,more);assertEquals(1,order);
    assertTrue(GlobalOsd.allowedSection("getMoreApps"));assertTrue(GlobalOsd.allowedSection("appsOrder"));
    LauncherControls.open(a,"appsOrder");assertFalse(OsdDialog.OPEN.isEmpty());
    OsdDialog d=OsdDialog.OPEN.get(OsdDialog.OPEN.size()-1);assertNotNull(find(d.body,"Alphabetical"));assertNotNull(find(d.body,"Custom"));
    OsdDialog.dismissAll();LauncherControls.open(a,"getMoreApps");assertFalse(OsdDialog.OPEN.isEmpty());
  }
  @Test public void landscapeKeepsOldCompactScaleAndHasNoMovedActions() {
    a.land=true;
    assertFalse(a.flip48());
    LinearLayout cell=(LinearLayout)a.cell(a.getApplicationInfo(),0);
    assertEquals(a.dp(32),cell.getChildAt(0).getLayoutParams().width);
    assertEquals(1,((TextView)cell.getChildAt(1)).getMaxLines());
    for(LauncherControls.MenuEntry e:LauncherControls.kitsunebiModel(a)) {
      assertNotEquals("getMoreApps",e.section);assertNotEquals("appsOrder",e.section);
    }
    a.land=false;a.updateHint();assertEquals(14f,((TextView)a.hint.getChildAt(0)).getTextSize(),0f);
  }
  View find(View v,String text) {
    if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return v;
    if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View got=find(((ViewGroup)v).getChildAt(i),text);if(got!=null)return got;}
    return null;
  }
}
