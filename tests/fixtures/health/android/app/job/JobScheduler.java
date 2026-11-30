package android.app.job; import java.util.*;
public class JobScheduler { public final List<JobInfo> jobs=new ArrayList<JobInfo>(); public int scheduled,cancelled;
  public List<JobInfo> getAllPendingJobs(){return new ArrayList<JobInfo>(jobs);} public int schedule(JobInfo j){scheduled++;jobs.add(j);return 1;}
  public void cancel(int id){cancelled++; for(JobInfo j:new ArrayList<JobInfo>(jobs)) if(j.id==id) jobs.remove(j);} }