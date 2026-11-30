package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/** Launcher foreground only. No receiver, job or background metadata pass can present setup.
 * Disk state and JobScheduler IPC stay on one worker; UI callbacks recheck lifecycle ownership.
 */
final class UpdaterSetup {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(new ThreadFactory(){
        public Thread newThread(Runnable r){Thread t=new Thread(r,"updater-consent");t.setDaemon(true);return t;}
    });
    private final Activity activity;
    private final Context app;
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean resumed,reading;
    private int generation;
    private android.app.Dialog dialog;
    UpdaterSetup(Activity a){activity=a;app=a.getApplicationContext();}
    void resume(){
        resumed=true;
        if(reading||dialog!=null)return;
        reading=true;final int request=++generation;
        IO.execute(new Runnable(){public void run(){
            boolean needed=false,failed=false;
            try{needed=!new UpdaterStore(app).read().automaticUpdatesAcknowledged;}
            catch(Exception unavailable){failed=true;}
            final boolean show=needed,retry=failed;
            main.post(new Runnable(){public void run(){
                reading=false;
                if(!resumed||activity.isFinishing()||activity.isDestroyed())return;
                if(request!=generation){resume();return;}
                if(retry){main.postDelayed(retryRead,1000);return;}
                if(!show)return;
                dialog=UpdaterAutomaticDialog.show(activity,UpdaterAutomaticPolicy.Mode.OFF,true,
                    new UpdaterAutomaticDialog.Choice(){public void save(final UpdaterAutomaticPolicy.Mode mode){
                        persist(mode);dialog=null;
                    }});
            }});
        }});
    }
    private final Runnable retryRead=new Runnable(){public void run(){if(resumed)resume();}};
    void pause(){
        resumed=false;++generation;main.removeCallbacks(retryRead);
        if(dialog!=null){android.app.Dialog closing=dialog;dialog=null;closing.dismiss();}
    }
    private void persist(final UpdaterAutomaticPolicy.Mode mode){
        final Context context=app;
        IO.execute(new Runnable(){public void run(){
            try{UpdaterSchedule.setMode(context,mode);}
            catch(Exception unavailable){
                // Never show a success or silently enable when acknowledgement failed.
                main.post(new Runnable(){public void run(){
                    if(resumed&&!activity.isFinishing())Toast.makeText(activity,
                        "Automatic update choice was not saved. Open Kitsunebi Updater to try again.",Toast.LENGTH_LONG).show();
                }});
            }
        }});
    }
}
