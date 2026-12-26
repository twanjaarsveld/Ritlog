package nl.ritlog.app;

import android.content.*;
import android.bluetooth.*;

public final class AutoReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        CrashLog.install(c);
        String action=i.getAction();
        if(Intent.ACTION_BOOT_COMPLETED.equals(action)){
            Store.hold(c,false);
            if(!Store.enabled(c)||!DriveService.backgroundAllowed(c))return;
            PendingResult pending=goAsync();
            CarProbe.check(c,pending::finish);return;
        }
        if(!BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)&&!BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action))return;
        try{
            BluetoothDevice d=i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if(d==null||!Store.device(c).equals(d.getAddress()))return;
            CarProbe.invalidate();
            if(BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)){
                Store.hold(c,false);
                DriveService.carDisconnected(c);
            }else if(Store.enabled(c)&&!Store.held(c)){
                DriveService.launch(c,DriveService.CONNECT);
            }
        }catch(RuntimeException|LinkageError e){CrashLog.status(c,"Bluetooth-gebeurtenis verwerken mislukt.",e);}
    }
}
