package nl.ritlog.app;
import android.app.job.*;
import android.content.*;
public final class DriveSyncJob extends JobService {
    static final int ID=6730;
    static void schedule(Context c){
        try{JobScheduler s=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if(s.getPendingJob(ID)==null)s.schedule(new JobInfo.Builder(ID,new ComponentName(c,DriveSyncJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true).build());
        }catch(Exception ignored){}
    }
    static void cancel(Context c){try{((JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(ID);}catch(Exception ignored){}}
    volatile JobParameters active;
    public boolean onStartJob(JobParameters p){CrashLog.install(this);try{if(!DriveCloud.linked(this)&&!FolderSync.linked(this))return false;active=p;ExportManager.retryPending(this,()->FolderBackup.retry(this,()->{if(active==p){active=null;jobFinished(p,false);}},false));return true;}catch(RuntimeException|LinkageError e){CrashLog.record(this,"Synchronisatiejob",e);active=null;return false;}}
    public boolean onStopJob(JobParameters p){active=null;return true;}
}
