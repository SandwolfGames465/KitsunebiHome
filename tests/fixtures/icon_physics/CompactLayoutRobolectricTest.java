package com.android.cts.kitsunebihome;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowSettings;
import androidx.recyclerview.widget.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,manifest=Config.NONE,qualifiers="w240dp-h320dp-mdpi",
 shadows=LauncherReturnRobolectricTest.Storage.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class CompactLayoutRobolectricTest {
  public static class Flip extends MainActivity { @Override boolean compact(){return true;} }
  ActivityController<Flip> controller; Flip a;
  @Before public void start() throws Exception {
    Context c=RuntimeEnvironment.getApplication(); ShadowSettings.setCanDrawOverlays(true);
    c.getSharedPreferences("k",0).edit().clear().putBoolean("permOnboarded",true)
      .putBoolean("dataHidden",true).putBoolean("hideDock",false).commit();
    new UpdaterStore(c).setAutomaticMode(UpdaterAutomaticPolicy.Mode.OFF);
    controller=Robolectric.buildActivity(Flip.class).setup().visible();a=controller.get();
  }
  @After public void stop(){OsdDialog.dismissAll();if(controller!=null)controller.pause().stop().destroy();}
  @Test public void compactColumnsAndNoDockNeverRewriteStoredPreferences(){
    assertEquals(3,a.homeAppsCols());
    assertNull(a.page.dock); assertNull(a.page.dockBox);
    assertFalse(a.sp.getBoolean("hideDock",true));
    assertTrue(a.headerHideSearch()); assertTrue(a.headerHideShop());
  }
  @Test public void gridMeasuresThreeViewportRows(){
    RecyclerView rv=new RecyclerView(a);
    GridLayoutManager lm=new GridLayoutManager(a,3);rv.setLayoutManager(lm);
    IconGrid grid=new IconGrid(a,a.page,IconLayout.APPS,3,rv,lm);
    rv.setPadding(0,4,0,4);
    rv.measure(View.MeasureSpec.makeMeasureSpec(240,View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(248,View.MeasureSpec.EXACTLY));rv.layout(0,0,240,248);
    IconGrid.Holder holder=grid.adapter.onCreateViewHolder(rv,0);
    holder.itemView.measure(View.MeasureSpec.makeMeasureSpec(80,View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
    assertEquals(80,holder.itemView.getMeasuredHeight());
  }
  @Test public void compactCellUsesOrientationSpecificApprovedSizing(){
    LinearLayout cell=(LinearLayout)a.cell(a.getApplicationInfo(),0);
    assertEquals(a.land ? a.dp(32) : 48,cell.getChildAt(0).getLayoutParams().width);
    assertEquals(a.land ? 1 : 2,((TextView)cell.getChildAt(1)).getMaxLines());
    assertEquals(0,cell.getMinimumHeight());
  }
}
