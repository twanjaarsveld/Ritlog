package nl.ritlog.app;

import android.content.*;
import android.util.AtomicFile;
import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class Store {
    static final String CHANGE="nl.ritlog.app.CHANGE";
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("settings",Context.MODE_PRIVATE);}
    static String device(Context c){return prefs(c).getString("device","");}
    static String name(Context c){return prefs(c).getString("deviceName","Geen auto gekozen");}
    static String resumeId(Context c){return prefs(c).getString("resumeTrip","");}
    static void armResume(Context c,String id){
        if(!prefs(c).edit().putString("resumeTrip",id).commit())throw new IllegalStateException("Hervatkeuze opslaan mislukt.");
        changed(c);
    }
    // A notification action may arrive just after Bluetooth disconnects. Permit it
    // for the active or most recent completed trip, never an older unrelated trip.
    static synchronized boolean setResumeForTrip(Context c,String id,boolean arm){
        if(id==null||id.isEmpty())return false;
        Trip current=active(c);if(current==null)current=latest(c);
        if(current==null||!id.equals(current.id))return false;
        if(!arm&&!id.equals(resumeId(c)))return false;
        armResume(c,arm?id:"");return true;
    }
    static Trip latest(Context c){List<Trip> l=all(c);return l.isEmpty()?null:l.get(l.size()-1);}
    static boolean held(Context c){return !device(c).isEmpty()&&device(c).equals(prefs(c).getString("heldDevice",""));}
    static void hold(Context c,boolean held){prefs(c).edit().putString("heldDevice",held?device(c):"").commit();}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static double odo(Context c){try{return Double.parseDouble(prefs(c).getString("odo",""));}catch(Exception e){return Double.NaN;}}
    static boolean odoExact(Context c){return prefs(c).getBoolean("odoExact",false);}
    static void setOdo(Context c,double n,boolean exact){prefs(c).edit().putString("odo",Trip.finite(n)?Double.toString(n):"").putBoolean("odoExact",exact).commit();FolderBackup.request(c);}
    static String vehicle(Context c){return prefs(c).getString("vehicleModel","");}
    static String plate(Context c){return prefs(c).getString("vehiclePlate","");}
    static boolean vehicleSet(Context c){return !vehicle(c).isEmpty()&&!plate(c).isEmpty();}
    static String vehicleLabel(Context c){return vehicleSet(c)?vehicle(c)+"  ·  "+plate(c):"Voertuig instellen";}
    static String initials(Context c){
        if(prefs(c).contains("initials"))return prefs(c).getString("initials","");
        List<Trip> list=all(c);return list.isEmpty()?"":list.get(list.size()-1).initials;
    }
    static AtomicFile file(Context c){return new AtomicFile(new File(c.getFilesDir(),"trips.json"));}
    static JSONObject db(Context c){
        AtomicFile f=file(c);
        try{return new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8));}
        catch(FileNotFoundException e){return new JSONObject();}
        catch(Exception e){throw new IllegalStateException("Rittenbestand kan niet gelezen worden",e);}
    }
    static void persist(Context c,JSONObject d){
        AtomicFile f=file(c); FileOutputStream out=null;
        try{out=f.startWrite();out.write(d.toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(out);}
        catch(Exception e){if(out!=null)f.failWrite(out);throw new IllegalStateException("Rit opslaan mislukt",e);}
    }
    static void changed(Context c){c.sendBroadcast(new Intent(CHANGE).setPackage(c.getPackageName()));try{RitlogWidget.scheduleRefresh(c);}catch(RuntimeException|LinkageError ignored){}}
    static void put(JSONObject j,String k,double v)throws JSONException{if(Trip.finite(v))j.put(k,v);}
    static JSONObject json(Trip t){
        try{
            JSONObject j=new JSONObject();
            j.put("id",t.id).put("start",t.start).put("end",t.end).put("lastFix",t.lastFix).put("meters",t.meters);
            put(j,"startLat",t.startLat);put(j,"startLon",t.startLon);put(j,"endLat",t.endLat);put(j,"endLon",t.endLon);
            put(j,"fromOdo",t.fromOdo);put(j,"toOdo",t.toOdo);put(j,"privateKm",t.privateKm);
            j.put("fromStreet",t.fromStreet).put("fromCity",t.fromCity).put("toStreet",t.toStreet).put("toCity",t.toCity).put("initials",t.initials);
            j.put("estimated",t.estimated).put("incomplete",t.incomplete).put("manual",t.manual).put("reviewed",t.reviewed);return j;
        }catch(JSONException e){throw new IllegalStateException(e);}
    }
    static Trip trip(JSONObject j){
        if(j==null)return null;
        Trip t=new Trip();t.id=j.optString("id",t.id);t.start=j.optLong("start");t.end=j.optLong("end");t.lastFix=j.optLong("lastFix");
        t.meters=j.optDouble("meters",0);t.startLat=j.optDouble("startLat");t.startLon=j.optDouble("startLon");
        t.endLat=j.optDouble("endLat");t.endLon=j.optDouble("endLon");t.fromOdo=j.optDouble("fromOdo");t.toOdo=j.optDouble("toOdo");t.privateKm=j.optDouble("privateKm");
        t.fromStreet=j.optString("fromStreet");t.fromCity=j.optString("fromCity");t.toStreet=j.optString("toStreet");t.toCity=j.optString("toCity");t.initials=j.optString("initials","");
        t.estimated=j.optBoolean("estimated",true);t.incomplete=j.optBoolean("incomplete");t.manual=j.optBoolean("manual");t.reviewed=j.optBoolean("reviewed",false);return t;
    }
    static synchronized Trip active(Context c){return trip(db(c).optJSONObject("active"));}
    static synchronized List<Trip> all(Context c){
        JSONArray a=db(c).optJSONArray("trips"); List<Trip> l=new ArrayList<>();
        if(a!=null)for(int i=0;i<a.length();i++){Trip t=trip(a.optJSONObject(i));if(t!=null)l.add(t);}
        l.sort(Comparator.comparingLong(x->x.start));return l;
    }
    static synchronized void active(Context c,Trip t){
        JSONObject d=db(c);try{if(t==null)d.remove("active");else d.put("active",json(t));persist(c,d);}catch(JSONException e){throw new IllegalStateException(e);}
    }
    static synchronized Trip reopenLast(Context c){
        String id=resumeId(c);
        if(id.isEmpty()||active(c)!=null)return null;
        Trip t=latest(c);if(t==null||!id.equals(t.id)){armResume(c,"");return null;}
        JSONObject d=db(c);JSONArray old=d.optJSONArray("trips"),a=new JSONArray();
        if(old!=null)for(int i=0;i<old.length();i++){JSONObject j=old.optJSONObject(i);if(j!=null&&!id.equals(j.optString("id")))a.put(j);}
        t.end=0;t.manual=false;t.reviewed=false;t.toStreet="";t.toCity="";
        // Retain the latest dashboard correction, the original GPS distance and origin.
        double odo=odo(c);if(Trip.finite(odo)&&odo>=t.meters/1000.0){t.fromOdo=odo-t.meters/1000.0;t.toOdo=odo;}
        try{d.put("trips",a);d.put("active",json(t));persist(c,d);}catch(JSONException e){throw new IllegalStateException(e);}
        armResume(c,"");return t;
    }
    static synchronized void finish(Context c,Trip t,boolean save){
        JSONObject d=db(c);d.remove("active");
        if(save){JSONArray old=d.optJSONArray("trips");JSONArray a=new JSONArray();if(old!=null)for(int i=0;i<old.length();i++){JSONObject j=old.optJSONObject(i);if(j!=null&&!t.id.equals(j.optString("id")))a.put(j);}a.put(json(t));
            try{d.put("trips",a);}catch(JSONException e){throw new IllegalStateException(e);}
        }
        persist(c,d);
        if(save&&Trip.finite(t.toOdo))setOdo(c,t.toOdo,!t.estimated);
        FolderBackup.request(c);changed(c);
    }
    static synchronized Trip get(Context c,String id){for(Trip t:all(c))if(t.id.equals(id))return t;return null;}
    static synchronized boolean edit(Context c,Trip t){ return edit(c,t,true); }
    static synchronized boolean markReviewed(Context c,String id){
        Trip t=get(c,id);if(t==null)return false;
        t.reviewed=true;return edit(c,t,false);
    }
    private static synchronized boolean edit(Context c,Trip t,boolean updateOdo){
        JSONObject d=db(c);JSONArray a=d.optJSONArray("trips");if(a==null)return false;
        for(int i=0;i<a.length();i++){JSONObject j=a.optJSONObject(i);if(j!=null&&j.optString("id").equals(t.id)){
            double previousEnd=j.optDouble("toOdo");
            try{a.put(i,json(t));persist(c,d);}catch(JSONException e){throw new IllegalStateException(e);}
            List<Trip> l=all(c);if(updateOdo&&!l.isEmpty()&&l.get(l.size()-1).id.equals(t.id)&&active(c)==null
                    &&Trip.finite(t.toOdo)&&Double.compare(odo(c),previousEnd)==0
                    &&Double.compare(t.toOdo,previousEnd)!=0)setOdo(c,t.toOdo,!t.estimated);
            FolderBackup.request(c);changed(c);return true;
        }}
        return false;
    }
    static synchronized void delete(Context c,String id){
        JSONObject d=db(c);JSONArray old=d.optJSONArray("trips");if(old==null)return;
        JSONArray a=new JSONArray();for(int i=0;i<old.length();i++){JSONObject j=old.optJSONObject(i);if(j!=null&&!j.optString("id").equals(id))a.put(j);}
        try{d.put("trips",a);persist(c,d);}catch(JSONException e){throw new IllegalStateException(e);}
        if(id.equals(resumeId(c)))armResume(c,"");FolderBackup.request(c);changed(c);
    }
    static synchronized void fillAddress(Context c,String id,long end,String[] from,String[] to){
        Trip t=get(c,id);if(t==null||t.end!=end)return;
        if(from!=null){if(t.fromStreet.isEmpty())t.fromStreet=from[0];if(t.fromCity.isEmpty())t.fromCity=from[1];}
        if(to!=null){if(t.toStreet.isEmpty())t.toStreet=to[0];if(t.toCity.isEmpty())t.toCity=to[1];}
        edit(c,t,false);
    }
    static synchronized JSONObject backupPayload(Context c)throws JSONException{
        if(active(c)!=null)return null;
        JSONArray rows=new JSONArray();for(Trip t:all(c))rows.put(json(t));
        JSONObject settings=new JSONObject();
        settings.put("vehicleModel",vehicle(c)).put("vehiclePlate",plate(c)).put("initials",initials(c))
               .put("odoExact",odoExact(c)).put("darkMode",prefs(c).getBoolean("darkMode",true));
        put(settings,"odo",odo(c));
        return new JSONObject().put("trips",rows).put("settings",settings);
    }
    static synchronized int restoreBackup(Context c,BackupData backup)throws Exception{
        if(active(c)!=null||DriveService.running)throw new IOException("Rond eerst de lopende rit af.");
        JSONObject d=db(c);
        JSONArray current=d.optJSONArray("trips");if(current==null)current=new JSONArray();
        JSONObject settings=backup.settings;
        String oldPlate=plate(c).replaceAll("[^A-Za-z0-9]","").toUpperCase(Locale.ROOT);
        String incoming=BackupData.plate(settings);
        if((!oldPlate.isEmpty()&&!incoming.isEmpty()&&!oldPlate.equals(incoming))
                ||(current.length()>0&&backup.trips.length()>0&&(oldPlate.isEmpty()||incoming.isEmpty())))
            throw new IOException("Back-up hoort bij een ander of onbekend voertuig.");
        JSONArray merged=BackupData.merge(current,backup);
        int added=merged.length()-current.length();
        // Keep the previous local data as an independent recovery checkpoint during restore.
        JSONObject before=backupPayload(c);
        if(before!=null){
            AtomicFile checkpoint=new AtomicFile(new File(c.getFilesDir(),"backup-before-restore.json"));
            FileOutputStream out=null;try{out=checkpoint.startWrite();out.write(BackupData.encode(before,System.currentTimeMillis()));checkpoint.finishWrite(out);}
            catch(Exception e){if(out!=null)checkpoint.failWrite(out);throw new IOException("Lokale veiligheidskopie mislukt.",e);}
        }
        d.put("trips",merged);persist(c,d);
        if(current.length()==0){
            SharedPreferences.Editor ed=prefs(c).edit().putString("vehicleModel",settings.getString("vehicleModel"))
                .putString("vehiclePlate",settings.getString("vehiclePlate")).putString("initials",settings.getString("initials"))
                .putBoolean("odoExact",settings.getBoolean("odoExact")).putBoolean("darkMode",settings.getBoolean("darkMode"));
            double odo=settings.optDouble("odo",Double.NaN);
            ed.putString("odo",Trip.finite(odo)?Double.toString(odo):"").remove("resumeTrip");
            if(!ed.commit())throw new IOException("Ritten hersteld, maar instellingen konden niet worden opgeslagen.");
        }
        changed(c);return added;
    }
}
