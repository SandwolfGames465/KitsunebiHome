package android.content;
import android.content.res.Resources; import java.util.*;
public class Context {
  public static final String ACTIVITY_SERVICE="activity",AUDIO_SERVICE="audio",MEDIA_SESSION_SERVICE="media_session",JOB_SCHEDULER_SERVICE="jobscheduler",CONNECTIVITY_SERVICE="connectivity";
  public final Map<String,Object> services=new HashMap<String,Object>(); public Resources res=new Resources(); public Intent battery; public String pkg="com.x";
  public final List<Object[]> receivers=Collections.synchronizedList(new ArrayList<Object[]>());
  final Map<String,SharedPreferences> prefs=new HashMap<String,SharedPreferences>();
  public Object getSystemService(String n){ return services.get(n); }
  public Resources getResources(){ return res; }
  public String getPackageName(){ return pkg; }
  public Context getApplicationContext(){ return this; }
  public Intent registerReceiver(BroadcastReceiver r, IntentFilter f){ if(r==null) return battery; receivers.add(new Object[]{r,f}); return null; }
  public void unregisterReceiver(BroadcastReceiver r){ for(Object[] o:new ArrayList<Object[]>(receivers)) if(o[0]==r){ receivers.remove(o); return; } throw new IllegalArgumentException("not registered"); }
  public void broadcast(String action){ for(Object[] o:new ArrayList<Object[]>(receivers)) if(((IntentFilter)o[1]).hasAction(action)) ((BroadcastReceiver)o[0]).onReceive(this,new Intent(action)); }
  public synchronized SharedPreferences getSharedPreferences(String n,int m){ SharedPreferences p=prefs.get(n); if(p==null){p=new SharedPreferences();prefs.put(n,p);} return p; }
}