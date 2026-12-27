package nl.ritlog.app;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Read-only release checks. No login, installation, or access to trip data. */
public final class UpdateCheckJob extends JobService {
    static final String REPOSITORY="twanjaarsveld/Ritlog";
    static final String RELEASES="https://github.com/"+REPOSITORY+"/releases";
    private static final String API="https://api.github.com/repos/"+REPOSITORY+"/releases/latest";
    private static final int JOB=6731,NOTICE=107;
    private static final String CHANNEL="ritlog_updates";
    private static final ExecutorService CHECKS=Executors.newSingleThreadExecutor();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static boolean checking;
    private volatile JobParameters active;

    static void schedule(Context c){
        try{JobScheduler s=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if(s!=null&&s.getPendingJob(JOB)==null)
                s.schedule(new JobInfo.Builder(JOB,new ComponentName(c,UpdateCheckJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(6*60*60*1000L).setPersisted(true).build());
        }catch(RuntimeException|LinkageError ignored){}
    }
    static String installed(Context c){
        try{return c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}catch(Exception e){return "2.0.1";}
    }
    static void openReleases(Context c){
        try{c.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(RELEASES)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
        catch(RuntimeException e){Toast.makeText(c,"Open Ritlog Releases op GitHub.",Toast.LENGTH_LONG).show();}
    }
    private static String fetch(String url,int max)throws Exception{
        URL u=new URL(url);
        HttpURLConnection conn=(HttpURLConnection)u.openConnection();
        conn.setConnectTimeout(6000);conn.setReadTimeout(6000);conn.setUseCaches(false);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept","application/vnd.github+json");
        conn.setRequestProperty("User-Agent","Ritlog-Android-UpdateCheck");
        conn.setRequestProperty("Cache-Control","no-cache");
        try{
            if(conn.getResponseCode()!=200)throw new IOException("Updatecontrole niet bereikbaar");
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>max)throw new IOException("Te groot updatebestand");out.write(buf,0,n);}
                return out.toString(StandardCharsets.UTF_8.name());
            }
        }finally{conn.disconnect();}
    }
    private static ReleaseVersion latest(){
        try{return GitHubRelease.parse(fetch(API,512*1024));}
        catch(Exception ignored){return null;}
    }
    private static void result(Context c,ReleaseVersion v,boolean manual){
        ReleaseVersion ours=ReleaseVersion.parse(installed(c));boolean newer=v!=null&&ours!=null&&v.compareTo(ours)>0;
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if(newer){
            boolean allowed=Build.VERSION.SDK_INT<33||c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED;
            if(allowed&&nm!=null&&nm.areNotificationsEnabled()&&!v.toString().equals(Store.prefs(c).getString("notified_update",""))){
                nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Ritlog app-updates",NotificationManager.IMPORTANCE_DEFAULT));
                NotificationChannel channel=nm.getNotificationChannel(CHANNEL);
                if(channel!=null&&channel.getImportance()!=NotificationManager.IMPORTANCE_NONE){
                    Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(RELEASES)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    PendingIntent pi=PendingIntent.getActivity(c,807,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                    nm.notify(NOTICE,new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.ic_drive)
                        .setContentTitle("Update Ritlog").setContentText("Ritlog "+v+" beschikbaar · tik om GitHub te openen")
                        .setContentIntent(pi).addAction(new Notification.Action.Builder(R.drawable.ic_drive,"Update app",pi).build()).setAutoCancel(true).build());
                    Store.prefs(c).edit().putString("notified_update",v.toString()).apply();
                }
            }
        }else if(v!=null&&nm!=null)nm.cancel(NOTICE);
        if(manual)Toast.makeText(c,v==null?"Updatecontrole tijdelijk niet bereikbaar.":newer?"Ritlog "+v+" beschikbaar. Open GitHub Releases.":"Ritlog is bijgewerkt.",Toast.LENGTH_LONG).show();
    }
    static void check(Context c,boolean manual){
        schedule(c);Context app=c.getApplicationContext();
        synchronized(UpdateCheckJob.class){
            if(checking){if(manual)Toast.makeText(c,"Updatecontrole bezig…",Toast.LENGTH_SHORT).show();return;}
            long last=Store.prefs(c).getLong("last_update_attempt",0);
            if(!manual&&System.currentTimeMillis()-last<30*60*1000L)return;
            checking=true;Store.prefs(c).edit().putLong("last_update_attempt",System.currentTimeMillis()).apply();
        }
        CHECKS.execute(()->{
            ReleaseVersion newest=latest();
            MAIN.post(()->{try{result(app,newest,manual);}catch(RuntimeException|LinkageError ignored){}
                finally{synchronized(UpdateCheckJob.class){checking=false;}}});
        });
    }
    @Override public boolean onStartJob(JobParameters p){
        active=p;
        CHECKS.execute(()->{
            ReleaseVersion newest=latest();
            MAIN.post(()->{if(active==p){try{result(getApplicationContext(),newest,false);}catch(RuntimeException|LinkageError ignored){}
                active=null;jobFinished(p,false);}});
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters p){active=null;return true;}
}
