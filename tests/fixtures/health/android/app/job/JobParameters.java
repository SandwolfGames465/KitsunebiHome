package android.app.job; import android.net.Network;
public class JobParameters { public Network network; public int jobId; public int getJobId(){return jobId;}
//D1
  public Network getNetwork(){return network;}
//D2
}