package android.app.job; import java.util.*; import android.content.Context;
public abstract class JobService extends Context { public Context app; public final List<Object[]> finished=Collections.synchronizedList(new ArrayList<Object[]>());
  public abstract boolean onStartJob(JobParameters p); public abstract boolean onStopJob(JobParameters p);
  public final void jobFinished(JobParameters p,boolean r){ finished.add(new Object[]{p,r}); }
  public Context getApplicationContext(){return app;} }