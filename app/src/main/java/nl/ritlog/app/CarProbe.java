package nl.ritlog.app;

import android.bluetooth.*;
import android.content.*;
import android.os.*;

// A bounded, non-owning Bluetooth query. Failed or timed-out queries are unknown,
// not a reason to close a saved trip or start a GPS service.
final class CarProbe {
    static int generation;
    static void invalidate(){generation++;}
    static void check(Context context,Runnable done){
        Context c=context.getApplicationContext();
        Probe probe=null;
        try{
            if(!Store.enabled(c)||Store.held(c)||DriveService.running||DriveService.startPending||Store.device(c).isEmpty()
                    ||!DriveService.btAllowed(c)||!DriveService.locationAllowed(c)){
                if(done!=null)done.run();return;
            }
            BluetoothManager bm=(BluetoothManager)c.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter=bm==null?null:bm.getAdapter();
            if(adapter==null){if(done!=null)done.run();return;}
            probe=new Probe(c,adapter,++generation,Store.device(c),done);
            probe.start();
        }catch(RuntimeException|LinkageError e){
            CrashLog.status(c,"Bluetooth-status kon niet worden gecontroleerd. Je ritten blijven bewaard.",e);
            if(probe!=null)probe.finish(null);else if(done!=null)done.run();
        }
    }
    private static final class Probe implements BluetoothProfile.ServiceListener {
        final Context c;final BluetoothAdapter adapter;final int request;final String device;final Runnable done;
        final Handler h=new Handler(Looper.getMainLooper());
        final Runnable timeout=()->finish(null);
        int waiting=2;boolean failed,finished;
        Probe(Context c,BluetoothAdapter a,int r,String d,Runnable done){this.c=c;adapter=a;request=r;device=d;this.done=done;}
        void start(){
            if(!adapter.isEnabled()){finish(false);return;}
            if(!adapter.getProfileProxy(c,this,BluetoothProfile.A2DP)){failed=true;waiting--;}
            if(!adapter.getProfileProxy(c,this,BluetoothProfile.HEADSET)){failed=true;waiting--;}
            if(waiting<=0)finish(null);else h.postDelayed(timeout,3500);
        }
        void finish(Boolean connected){
            if(finished)return;finished=true;h.removeCallbacks(timeout);
            try{
                if(request!=generation||!device.equals(Store.device(c))||!Store.enabled(c)||DriveService.running||DriveService.startPending||Store.held(c))return;
                if(Boolean.TRUE.equals(connected)){DriveService.launch(c,DriveService.CONNECT);return;}
                if(Boolean.FALSE.equals(connected)){
                    Trip t=Store.active(c);
                    if(t!=null&&!t.manual)TripFinish.finish(c,t,t.lastFix>0?t.lastFix:System.currentTimeMillis(),true);
                    Store.prefs(c).edit().putBoolean("connected",false).apply();Store.changed(c);
                }
            }catch(RuntimeException|LinkageError e){
                CrashLog.status(c,"Rit herstellen mislukt. De gegevens zijn niet gewist.",e);
            }finally{if(done!=null)try{done.run();}catch(RuntimeException e){CrashLog.record(c,"Bluetooth afronden",e);}}
        }
        @Override public void onServiceConnected(int profile,BluetoothProfile proxy){
            h.post(()->{
                boolean found=false,ok=true;
                try{for(BluetoothDevice d:proxy.getConnectedDevices())if(device.equals(d.getAddress()))found=true;}
                catch(RuntimeException e){ok=false;CrashLog.record(c,"Bluetooth-profiel uitlezen",e);}
                finally{try{adapter.closeProfileProxy(profile,proxy);}catch(RuntimeException e){CrashLog.record(c,"Bluetooth-profiel sluiten",e);}}
                if(finished)return;
                if(!ok)failed=true;
                if(found)finish(true);else if(--waiting<=0)finish(failed?null:false);
            });
        }
        @Override public void onServiceDisconnected(int profile){}
    }
}
