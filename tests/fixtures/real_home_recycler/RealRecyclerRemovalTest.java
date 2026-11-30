package com.android.cts.kitsunebihome;
import android.content.pm.*; import android.graphics.drawable.*; import android.os.*; import android.view.*;
import androidx.recyclerview.widget.RecyclerView; import java.util.*; import org.junit.*; import static org.junit.Assert.*;
import org.junit.runner.RunWith; import org.robolectric.*; import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28,manifest=Config.NONE) @LooperMode(LooperMode.Mode.PAUSED)
public class RealRecyclerRemovalTest {
 MainActivity a; HomeFavoritesGrid g;
 ApplicationInfo app(final String s){return new ApplicationInfo(){ {packageName=s;} public CharSequence loadLabel(PackageManager p){return s;} public Drawable loadIcon(PackageManager p){return new ColorDrawable(0xff123456);} };}
 List<ApplicationInfo> list(int n){List<ApplicationInfo> l=new ArrayList<>();for(int i=0;i<n;i++)l.add(app("pkg"+i));return l;}
 void setup(int n){a=Robolectric.buildActivity(MainActivity.class).setup().visible().get();g=HomeFavoritesGrid.build(a,list(n),3);a.setContentView(g.rv);layout();}
 void layout(){g.rv.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY));g.rv.layout(0,0,600,600);}
 @Test public void firstMiddleLastSole(){for(int i:new int[]{0,2,4}){setup(5);List<ApplicationInfo> fresh=new ArrayList<>(g.apps);fresh.remove(i);g.pending.set(4);g.entry.entering=true;g.submit(fresh);layout();assertEquals(4,g.rv.getAdapter().getItemCount());assertEquals(-1,g.pending.pos);for(int j=0;j<4;j++)assertEquals(fresh.get(j).packageName,((android.widget.TextView)((android.widget.LinearLayout)g.lm.findViewByPosition(j)).getChildAt(1)).getText());}setup(1);g.submit(list(0));layout();assertEquals(0,g.rv.getAdapter().getItemCount());assertEquals(0,g.rv.getChildCount());}
 @Test public void notificationsAndSnapshot(){setup(5);final int[] changed={0};g.rv.getAdapter().registerAdapterDataObserver(new RecyclerView.AdapterDataObserver(){public void onChanged(){changed[0]++;}});List<ApplicationInfo> fresh=list(2);g.submit(fresh);fresh.clear();layout();assertEquals(2,g.apps.size());assertEquals(1,changed[0]);}
 @Test public void layoutTimeDefersAndLatestWins(){setup(5);g.rv.addItemDecoration(new RecyclerView.ItemDecoration(){boolean done;public void onDraw(android.graphics.Canvas c,RecyclerView p,RecyclerView.State s){} public void getItemOffsets(android.graphics.Rect out,View v,RecyclerView p,RecyclerView.State s){if(!done){done=true;assertTrue(p.isComputingLayout());List<ApplicationInfo> old=list(3);g.submit(old);g.submit(list(1));old.clear();assertEquals(5,g.apps.size());}}});g.rv.requestLayout();layout();Shadows.shadowOf(Looper.getMainLooper()).idle();layout();assertEquals(1,g.apps.size());assertEquals(1,g.rv.getAdapter().getItemCount());}
}
