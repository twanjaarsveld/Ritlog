package nl.ritlog.app;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.*;
import android.os.*;
import android.util.Log;
import java.util.*;

public final class DriveService extends Service implements LocationListener {
    static final String MONITOR="monitor",CONNECT="connect",DISCONNECT="disconnect",MANUAL="manual",END="end",OFF="off",REFRESH="refresh";
    static final String RESUME_NEXT="resume_next",CANCEL_RESUME="cancel_resume",EXTRA_TRIP_ID="trip_id";
    static final String CHANNEL="ritlog_tracking";
    static final int NOTICE=100;
    static volatile boolean running=false;
    static boolean startPending,connectionExpected;
    static final Handler main=new Handler(Looper.getMainLooper());
    static final Runnable resetPending=()->startPending=false;
    // Activity and service both run their state changes on Android's main looper.
    private static DriveService instance;
    static void setCurrentOdo(Context context,double n){
        if(Looper.myLooper()!=Looper.getMainLooper())throw new IllegalStateException("Tellerstand wijzigen vereist het hoofdscherm.");
        if(!Trip.validOdo(n))throw new IllegalArgumentException("Voer een geldige hele kilometerstand in.");
        DriveService service=instance;
        Trip t=service!=null&&service.active!=null?service.active:Store.active(context);
        if(t!=null){
            t.correctCurrentOdo(n);
            Store.active(context,t);
            // Preserve the actual reading even if the current trip is later discarded.
        }
        Store.setOdo(context,n,true);
        Store.changed(context);
        if(service!=null&&running)service.notifyState();
    }
    
    Handler h;LocationManager lm;BluetoothAdapter adapter;Trip active;Location last;boolean connected, gpsOn, hadProfile, resumedPause;
    BluetoothProfile audio, headset;
    long lastSampleTime;int missed;boolean shuttingDown;
    static boolean has(Context c,String perm){return c.checkSelfPermission(perm)==PackageManager.PERMISSION_GRANTED;}
    static boolean btAllowed(Context c){return Build.VERSION.SDK_INT<31||has(c,Manifest.permission.BLUETOOTH_CONNECT);}
    static boolean locationAllowed(Context c){return has(c,Manifest.permission.ACCESS_FINE_LOCATION);}
    static boolean backgroundAllowed(Context c){return Build.VERSION.SDK_INT<29||has(c,Manifest.permission.ACCESS_BACKGROUND_LOCATION);}
    static boolean launch(Context c,String action){
        CrashLog.install(c);
        try{
            if(MONITOR.equals(action)||REFRESH.equals(action)){CarProbe.check(c,null);return true;}
            if(END.equals(action)||OFF.equals(action)){
                CarProbe.invalidate();connectionExpected=false;
                if(instance!=null&&running){instance.endTrip(END.equals(action));return true;}
                Trip t=Store.active(c);if(t!=null)TripFinish.finish(c,t,System.currentTimeMillis(),false);
                Store.changed(c);return true;
            }
            if(CONNECT.equals(action)){
                connectionExpected=true;
                if(instance!=null&&running){instance.found();return true;}
                if(startPending)return true;
            }
            // Prevent Android from starting a location service that cannot acquire its required permission.
            if(!locationAllowed(c)||!btAllowed(c)){
                CrashLog.status(c,"Geef Bluetooth en nauwkeurige locatie toegang.",null);return false;
            }
            if(!MainActivity.visible&&!backgroundAllowed(c)){
                CrashLog.status(c,"Geef locatie ‘Altijd toestaan’ om ritten automatisch op de achtergrond te starten.",null);return false;
            }
            startPending=true;
            main.removeCallbacks(resetPending);main.postDelayed(resetPending,15000);
            c.startForegroundService(new Intent(c,DriveService.class).setAction(action));return true;
        }catch(RuntimeException|LinkageError e){
            startPending=false;main.removeCallbacks(resetPending);
            CrashLog.status(c,"Android kon de rit niet starten. Open Ritlog en controleer locatierechten.",e);return false;
        }
    }
    static boolean setResume(Context c,String id,boolean arm){
        try{
            if(!Store.setResumeForTrip(c,id,arm))return false;
            DriveService service=instance;
            if(service!=null&&running)service.notifyState();
            return true;
        }catch(RuntimeException e){CrashLog.status(c,"Hervatkeuze opslaan mislukt.",e);return false;}
    }
    static void carDisconnected(Context c){
        connectionExpected=false;
        if(instance!=null&&running){instance.lost();return;}
        Trip t=Store.active(c);
        if(t!=null&&!t.manual)TripFinish.finish(c,t,t.lastFix>0?t.lastFix:System.currentTimeMillis(),true);
        Store.prefs(c).edit().putBoolean("connected",false).apply();Store.changed(c);
    }
    boolean isCar(BluetoothDevice d){try{return d!=null&&Store.device(this).equals(d.getAddress());}catch(Exception e){return false;}}
    final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            String a=i.getAction();BluetoothDevice d=i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if(BluetoothAdapter.ACTION_STATE_CHANGED.equals(a)){
                if(i.getIntExtra(BluetoothAdapter.EXTRA_STATE,-1)==BluetoothAdapter.STATE_OFF){Store.hold(c,false);lost();}return;
            }
            if(!isCar(d))return;
            if(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(a)||BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED.equals(a)){
                if(i.getIntExtra(BluetoothProfile.EXTRA_STATE,-1)==BluetoothProfile.STATE_CONNECTED){hadProfile=true;found();}
                else h.postDelayed(()->checkProfiles(),2500);
            }
        }
    };
    final BluetoothProfile.ServiceListener profiles=new BluetoothProfile.ServiceListener(){
        public void onServiceConnected(int p,BluetoothProfile proxy){h.post(()->{if(shuttingDown||instance!=DriveService.this){try{adapter.closeProfileProxy(p,proxy);}catch(Exception ignored){}return;}if(p==BluetoothProfile.A2DP)audio=proxy;else if(p==BluetoothProfile.HEADSET)headset=proxy;checkProfiles();});}
        public void onServiceDisconnected(int p){h.post(()->{if(p==BluetoothProfile.A2DP)audio=null;else if(p==BluetoothProfile.HEADSET)headset=null;});}
    };
    final Runnable poll=new Runnable(){public void run(){if(shuttingDown)return;try{checkProfiles();ExportManager.retryPending(DriveService.this);notifyState();}catch(RuntimeException e){CrashLog.record(DriveService.this,"Rit bijwerken",e);}if(!shuttingDown)h.postDelayed(this,12000);}};
    @Override public void onCreate(){
        super.onCreate();CrashLog.install(this);instance=this;h=new Handler(Looper.getMainLooper());lm=(LocationManager)getSystemService(LOCATION_SERVICE);
        BluetoothManager bm=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);adapter=bm==null?null:bm.getAdapter();
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Ritregistratie",NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("Alleen lopende ritten");nm.createNotificationChannel(channel);
    }
    boolean listenersStarted;
    void startListeners(){
        if(listenersStarted)return;listenersStarted=true;
        try{
            IntentFilter filter=new IntentFilter();filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
            filter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);filter.addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,Context.RECEIVER_EXPORTED);else registerReceiver(receiver,filter);
            if(adapter!=null&&btAllowed(this)){adapter.getProfileProxy(this,profiles,BluetoothProfile.A2DP);adapter.getProfileProxy(this,profiles,BluetoothProfile.HEADSET);}
        }catch(RuntimeException e){CrashLog.record(this,"Bluetooth-monitor starten",e);}
        h.postDelayed(poll,12000);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        String action=intent==null?CONNECT:intent.getAction();
        if(RESUME_NEXT.equals(action)||CANCEL_RESUME.equals(action)){
            setResume(this,intent.getStringExtra(EXTRA_TRIP_ID),RESUME_NEXT.equals(action));
            if(!running&&!startPending)stopSelf(startId);
            return START_NOT_STICKY;
        }
        startPending=false;main.removeCallbacks(resetPending);
        if(END.equals(action)||OFF.equals(action)){
            try{endTrip(END.equals(action));}catch(RuntimeException e){fail("Rit afsluiten mislukt; de gegevens blijven bewaard.",e);}
            return START_NOT_STICKY;
        }
        // Fulfil the foreground-service start contract immediately, before reading or writing trip data.
        // On Android 12+ establish the Bluetooth foreground service first. The location promotion
        // is separate, so a denied location permission can be handled without a startup timeout.
        try{
            if(Build.VERSION.SDK_INT>=31&&btAllowed(this))
                startForeground(NOTICE,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else if(Build.VERSION.SDK_INT>=29)
                startForeground(NOTICE,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(NOTICE,notification());
        }catch(RuntimeException e){fail("Android weigerde de achtergrondservice te starten.",e);return START_NOT_STICKY;}
        try{
            if(!locationAllowed(this)||!btAllowed(this)){
                fail("Geef Bluetooth en nauwkeurige locatie toegang.",null);return START_NOT_STICKY;
            }
            if(!MANUAL.equals(action)&&(!Store.enabled(this)||Store.held(this)||!connectionExpected)){
                shutdown();return START_NOT_STICKY;
            }
            if(Build.VERSION.SDK_INT>=29){
                int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION;
                if(Build.VERSION.SDK_INT>=31)type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE;
                startForeground(NOTICE,notification(),type);
            }
            running=true;shuttingDown=false;
            Store.prefs(this).edit().remove("error").apply();
            boolean recovering=active==null;
            if(recovering)active=Store.active(this);
            connected=CONNECT.equals(action)||connected;
            if(recovering&&active!=null){active.incomplete=true;Store.active(this,active);}
            if(active==null&&CONNECT.equals(action)){
                active=Store.reopenLast(this);
                if(active!=null){resumedPause=true;ExportManager.refresh(this,active.month());}
            }
            if(active==null){
                active=new Trip();active.start=System.currentTimeMillis();active.fromOdo=Store.odo(this);active.initials=Store.initials(this);active.manual=MANUAL.equals(action);active.estimated=true;
                Store.active(this,active);
            }
            startListeners();startGps();checkProfiles();notifyState();return START_NOT_STICKY;
        }catch(RuntimeException|LinkageError e){
            fail("Rit starten mislukt. Controleer locatie ‘Altijd toestaan’.",e);
            return START_NOT_STICKY;
        }
    }
    void fail(String message,Throwable error){
        CrashLog.status(this,message,error);
        if(active!=null){try{active.incomplete=true;Store.active(this,active);}catch(RuntimeException e){CrashLog.record(this,"Rit veiligstellen",e);}}
        shutdown();
    }
    void checkProfiles(){
        if(!running||!Store.enabled(this))return;
        if(adapter==null||!btAllowed(this))return;
        try{
            if(!adapter.isEnabled()){if(connected)lost();return;}
            boolean found=false;
            if(audio!=null)for(BluetoothDevice d:audio.getConnectedDevices())if(isCar(d))found=true;
            if(headset!=null)for(BluetoothDevice d:headset.getConnectedDevices())if(isCar(d))found=true;
            if(found){hadProfile=true;missed=0;found();}
            else if(hadProfile&&audio!=null&&headset!=null&&++missed>=2){hadProfile=false;missed=0;lost();}
        }catch(Exception ignored){}
    }
    void found(){
        if(shuttingDown||!running)return;
        connected=true;missed=0;
        if(active!=null&&!gpsOn)startGps();notifyState();
    }
    void lost(){
        if(shuttingDown)return;
        connectionExpected=false;connected=false;hadProfile=false;missed=0;Store.hold(this,false);
        if(active!=null&&!active.manual){
            Trip t=active;active=null;stopGps();
            try{TripFinish.finish(this,t,System.currentTimeMillis(),false);}catch(RuntimeException e){CrashLog.status(this,"Rit afsluiten mislukt; opgeslagen gegevens blijven bewaard.",e);}finally{shutdown();}
        }else notifyState(); // A manual trip is independent of car Bluetooth.
    }
    void stopGps(){
        try{lm.removeUpdates(this);}catch(Exception ignored){}gpsOn=false;last=null;lastSampleTime=0;
    }
    void endTrip(boolean manualEnd){
        if(manualEnd&&connected)Store.hold(this,true);
        Trip t=active!=null?active:Store.active(this);active=null;stopGps();
        try{if(t!=null)TripFinish.finish(this,t,System.currentTimeMillis(),false);}finally{shutdown();}
    }
    void shutdown(){
        shuttingDown=true;running=false;stopGps();
        try{stopForeground(STOP_FOREGROUND_REMOVE);}catch(RuntimeException e){CrashLog.record(this,"Melding verwijderen",e);}
        try{Store.prefs(this).edit().putBoolean("connected",false).apply();Store.changed(this);}finally{stopSelf();}
    }
    void startGps(){
        if(gpsOn||active==null)return;
        try{
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,2000,3,this,Looper.getMainLooper());gpsOn=true;
            if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)){active.incomplete=true;Store.active(this,active);}
        }catch(Exception e){active.incomplete=true;Store.active(this,active);Store.prefs(this).edit().putString("error","GPS is niet beschikbaar.").apply();}
    }
    @Override public void onLocationChanged(Location location){
        try{recordLocation(location);}catch(RuntimeException e){fail("GPS-registratie onderbroken. Open Ritlog om te herstellen.",e);}
    }
    void recordLocation(Location location){
        if(active==null||!gpsOn||(!active.manual&&!connected))return;
        if(!location.hasAccuracy()||location.getAccuracy()>35||Math.abs(System.currentTimeMillis()-location.getTime())>20000)return;
        if(last==null){
            if(!Trip.finite(active.startLat)){active.startLat=location.getLatitude();active.startLon=location.getLongitude();if(location.getTime()-active.start>60000)active.incomplete=true;}
            else if(resumedPause){
                if(Trip.finite(active.endLat)&&Trip.finite(active.endLon)){
                    float[] gap=new float[1];Location.distanceBetween(active.endLat,active.endLon,location.getLatitude(),location.getLongitude(),gap);
                    if(gap[0]>100)active.incomplete=true;
                }
            }else if(active.lastFix>0&&location.getTime()-active.lastFix>30000)active.incomplete=true;
            resumedPause=false;
            last=location;
        }else{
            long dt=location.getElapsedRealtimeNanos()-last.getElapsedRealtimeNanos();double seconds=dt/1e9;
            double sampleGap=lastSampleTime==0?seconds:(location.getElapsedRealtimeNanos()-lastSampleTime)/1e9;
            if(seconds<=0)return;
            double distance=last.distanceTo(location);
            if(sampleGap>120&&distance>40){active.incomplete=true;last=location;}
            else if(distance/seconds>65){active.incomplete=true;return;}
            else if(distance>=Math.max(7,Math.min(16,(last.getAccuracy()+location.getAccuracy())/2))
                &&(!location.hasSpeed()||location.getSpeed()>0.7f||distance>30)){
                active.meters+=distance;last=location;
            }
        }
        lastSampleTime=location.getElapsedRealtimeNanos();
        active.endLat=location.getLatitude();active.endLon=location.getLongitude();active.lastFix=location.getTime();
        if(Trip.finite(active.fromOdo))active.toOdo=active.fromOdo+active.meters/1000.0;
        Store.active(this,active);notifyState();
    }
    @Override public void onProviderDisabled(String provider){if(active!=null){active.incomplete=true;Store.active(this,active);}notifyState();}
    @Override public void onProviderEnabled(String provider){}
    @Override public void onStatusChanged(String provider,int status,Bundle extras){}
    Notification notification(){
        Intent open=new Intent(this,MainActivity.class);PendingIntent p=PendingIntent.getActivity(this,1,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        String title="Ritlog · Rit registreren";
        boolean armed=active!=null&&active.id.equals(Store.resumeId(this));
        String content=active==null?"Rit starten":String.format(new Locale("nl","NL"),"%.0f km · %s",active.wholeKm(),active.manual?"handmatige rit":"GPS actief");
        if(armed)content+=" · Hervat bij volgend vertrek";
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_drive).setContentTitle(title).setContentText(content).setStyle(new Notification.BigTextStyle().bigText(content)).setContentIntent(p).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_SERVICE);
        if(active!=null){
            // Arm while still connected; normal tracking continues until disconnect.
            // Trip-specific immutable identity prevents an old action targeting a new trip.
            String action=armed?CANCEL_RESUME:RESUME_NEXT;
            Intent resume=new Intent(this,DriveService.class).setAction(action)
                .setData(android.net.Uri.parse("ritlog://rit/"+android.net.Uri.encode(active.id)+"/"+action))
                .putExtra(EXTRA_TRIP_ID,active.id);
            PendingIntent next=PendingIntent.getService(this,armed?4:3,resume,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(R.drawable.ic_drive,armed?"Annuleer hervat":"Hervat bij vertrek",next);
            PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,DriveService.class).setAction(END),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(R.drawable.ic_drive,"Stop rit",stop);
        }
        return b.build();
    }
    void notifyState(){
        Store.prefs(this).edit().putBoolean("connected",connected).apply();Store.changed(this);
        if(running&&active!=null)try{getSystemService(NotificationManager.class).notify(NOTICE,notification());}catch(Exception ignored){}
    }
    @Override public void onDestroy(){
        shuttingDown=true;if(instance==this){instance=null;running=false;}h.removeCallbacksAndMessages(null);try{unregisterReceiver(receiver);}catch(Exception ignored){}try{lm.removeUpdates(this);}catch(Exception ignored){}
        if(adapter!=null)try{if(audio!=null)adapter.closeProfileProxy(BluetoothProfile.A2DP,audio);if(headset!=null)adapter.closeProfileProxy(BluetoothProfile.HEADSET,headset);}catch(Exception ignored){}
        if(active!=null){try{active.incomplete=true;Store.active(this,active);}catch(RuntimeException e){CrashLog.record(this,"Rit bewaren bij afsluiten",e);}}
        Store.changed(this);super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
