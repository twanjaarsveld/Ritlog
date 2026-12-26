package nl.ritlog.app;

import android.content.*;
import android.net.Uri;
import android.util.AtomicFile;
import android.location.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import android.os.Build;

final class ExportManager {
    static final String MIME="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private static final ExecutorService geo=Executors.newSingleThreadExecutor();
    static String filename(String month){return "rittenstaat-"+month+".xlsx";}
    static File local(Context c,String month){File dir=new File(c.getFilesDir(),"excel");dir.mkdirs();return new File(dir,filename(month));}
    static String uri(Context c,String month){return Store.prefs(c).getString("export."+month,"");}
    static String status(Context c,String month){return Store.prefs(c).getString("sync."+month,"Nog niet geëxporteerd");}
    static void link(Context c,String month,Uri uri){Store.prefs(c).edit().putString("export."+month,uri.toString()).commit();refresh(c,month);}
    static void unlink(Context c,String month){Store.prefs(c).edit().remove("export."+month).putString("sync."+month,"Lokale Excel · niet gekoppeld").commit();Store.changed(c);}
    static final Set<String> pending=new HashSet<>();
    static synchronized void retryPending(Context c){retryPending(c,null);}
    static synchronized void retryPending(Context context,Runnable done){
        Context c=context.getApplicationContext();
        boolean linked=DriveCloud.linked(c)||FolderSync.linked(c);
        if(linked)DriveSyncJob.schedule(c);
        long now=System.currentTimeMillis();
        Set<String> months=new HashSet<>();
        for(String key:Store.prefs(c).getAll().keySet()){
            if(key.startsWith("dirty.")&&Store.prefs(c).getBoolean(key,false))months.add(key.substring(6));
            if(key.startsWith("export.")&&status(c,key.substring(7)).contains("mislukt"))months.add(key.substring(7));
        }
        if(linked){
            String current=Trip.format(now,"yyyy-MM");
            if(DriveCloud.linked(c)?Store.prefs(c).getString("drive.file."+current,"").isEmpty():Store.prefs(c).getString("tree.file."+current,"").isEmpty())months.add(current);
        }
        for(String m:months)if((linked||!uri(c,m).isEmpty())&&!pending.contains(m)&&now-Store.prefs(c).getLong("attempt."+m,0)>120000)refresh(c,m);
        if(done!=null)queue.execute(done);
    }
    static synchronized void refreshAll(Context c,String month){
        Set<String> months=new TreeSet<>();months.add(month);
        for(Trip t:Store.all(c))months.add(t.month());
        for(String key:Store.prefs(c).getAll().keySet())if(key.startsWith("dirty."))months.add(key.substring(6));
        for(String m:months)refresh(c,m);
    }
    static synchronized void refresh(Context context,String month){
        Context c=context.getApplicationContext();
        if(!month.matches("[0-9]{4}-(0[1-9]|1[0-2])"))return;
        android.content.SharedPreferences prefs=Store.prefs(c);
        long rev=prefs.getLong("revision."+month,0)+1;
        prefs.edit().putLong("revision."+month,rev).putBoolean("dirty."+month,true).commit();
        if(!pending.add(month))return;
        queue.execute(()->{
            for(;;){
                long writing=prefs.getLong("revision."+month,0);
                prefs.edit().putLong("attempt."+month,System.currentTimeMillis()).apply();
                String state;boolean synced=false;AtomicFile f=new AtomicFile(local(c,month));FileOutputStream stream=null;
                try{
                    stream=f.startWrite();final FileOutputStream dest=stream;
                    try(InputStream template=c.getAssets().open("rittenstaat.xlsx")){
                        XlsxWriter.write(template,new FilterOutputStream(dest){@Override public void close()throws IOException{flush();}},month,Store.all(c),Store.vehicle(c),Store.plate(c));
                    }
                    f.finishWrite(stream);stream=null;
                    String u=uri(c,month);
                    if(!Store.vehicleSet(c))state="Excel lokaal bijgewerkt · stel voertuig in voor synchronisatie";
                    else if(DriveCloud.linked(c)){
                        DriveCloud.upload(c,month,f.getBaseFile());
                        synced=true;state="Google Drive bijgewerkt · "+Trip.format(System.currentTimeMillis(),"dd-MM HH:mm");
                    }else if(FolderSync.linked(c)){
                        FolderSync.upload(c,month,f.getBaseFile());synced=true;state="Maandbestand in map bijgewerkt · "+Trip.format(System.currentTimeMillis(),"dd-MM HH:mm");
                    }else if(!u.isEmpty()){
                        try(InputStream src=new FileInputStream(f.getBaseFile());OutputStream dst=c.getContentResolver().openOutputStream(Uri.parse(u),"wt")){
                            if(dst==null)throw new IOException("Geen schrijfrechten");byte[] b=new byte[8192];int n;while((n=src.read(b))!=-1)dst.write(b,0,n);
                        }
                        synced=true;state="Gekoppeld bestand geschreven · "+Trip.format(System.currentTimeMillis(),"dd-MM HH:mm");
                    }else state="Excel lokaal bijgewerkt · "+Trip.format(System.currentTimeMillis(),"HH:mm");
                }catch(Exception e){
                    if(stream!=null)f.failWrite(stream);
                    state="Synchroniseren mislukt · "+DriveCloud.safeError(e);
                }
                synchronized(ExportManager.class){
                    prefs.edit().putString("sync."+month,state).apply();
                    if(prefs.getLong("revision."+month,0)==writing){
                        prefs.edit().putBoolean("dirty."+month,!synced).commit();pending.remove(month);Store.changed(c);break;
                    }
                }
                Store.changed(c);
            }
        });
    }
    static String[] lookup(Context c,double lat,double lon){
        if(!Trip.finite(lat)||!Trip.finite(lon)||!Geocoder.isPresent())return null;
        try{
            Geocoder g=new Geocoder(c,new Locale("nl","NL"));List<Address> l=g.getFromLocation(lat,lon,1);
            if(l==null||l.isEmpty())return null;Address a=l.get(0);
            String street=a.getThoroughfare();if(street==null)street=a.getFeatureName();
            if(street!=null&&a.getSubThoroughfare()!=null&&!street.endsWith(" "+a.getSubThoroughfare()))street+=" "+a.getSubThoroughfare();
            String city=a.getLocality();if(city==null)city=a.getSubAdminArea();if(city==null)city=a.getSubLocality();
            return new String[]{street==null?"":street,city==null?"":city};
        }catch(Exception e){return null;}
    }
    static void resolve(Context context,Trip t){
        Context c=context.getApplicationContext();geo.execute(()->{
            String[] from=lookup(c,t.startLat,t.startLon),to=lookup(c,t.endLat,t.endLon);
            if(from!=null||to!=null){Store.fillAddress(c,t.id,t.end,from,to);refresh(c,t.month());}
        });
    }
}
