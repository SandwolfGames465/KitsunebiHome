package android.app.job; import android.content.ComponentName;
public class JobInfo { public static final int NETWORK_TYPE_UNMETERED=2; public int id,net; public boolean charging,persisted; public long period;
  public int getId(){return id;}
  public static class Builder { JobInfo j=new JobInfo(); public Builder(int id,ComponentName c){j.id=id;}
    public Builder setRequiredNetworkType(int n){j.net=n;return this;} public Builder setRequiresCharging(boolean b){j.charging=b;return this;}
    public Builder setPersisted(boolean b){j.persisted=b;return this;} public Builder setPeriodic(long p){j.period=p;return this;} public JobInfo build(){return j;} } }