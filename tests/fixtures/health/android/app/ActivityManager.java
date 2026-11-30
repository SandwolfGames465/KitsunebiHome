package android.app; import java.util.*;
public class ActivityManager { public List<RunningAppProcessInfo> procs=new ArrayList<RunningAppProcessInfo>();
  public List<RunningAppProcessInfo> getRunningAppProcesses(){return procs;}
  public static class RunningAppProcessInfo { public int uid,pid; public String processName; public RunningAppProcessInfo(int u,int p,String n){uid=u;pid=p;processName=n;} } }