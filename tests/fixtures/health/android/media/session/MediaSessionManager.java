package android.media.session; import java.util.*; import android.content.ComponentName;
public class MediaSessionManager { public List<MediaController> list=new ArrayList<MediaController>(); public boolean deny;
  public List<MediaController> getActiveSessions(ComponentName c){ if(deny) throw new SecurityException("no listener"); return list; } }