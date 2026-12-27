package nl.ritlog.app;

import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Versioned, checksummed portable data. No OAuth, device addresses or storage grants. */
final class BackupData {
    static final int MAX_BYTES=32*1024*1024;
    final JSONObject payload;
    final JSONArray trips;
    final JSONObject settings;
    final long createdAt;
    final String hash;
    private BackupData(JSONObject payload,long createdAt,String hash)throws JSONException{
        this.payload=payload;this.createdAt=createdAt;this.hash=hash;
        this.trips=payload.getJSONArray("trips");this.settings=payload.getJSONObject("settings");
    }
    static String sha(byte[] bytes){
        try{
            byte[] sum=MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder b=new StringBuilder();for(byte v:sum)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    static byte[] read(InputStream in)throws IOException{
        if(in==null)throw new IOException("Bestand kan niet worden geopend.");
        try(InputStream source=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=source.read(buf))!=-1){if(out.size()+n>MAX_BYTES)throw new IOException("Back-up is te groot.");out.write(buf,0,n);}return out.toByteArray();
        }
    }
    static byte[] encode(JSONObject payload,long time)throws JSONException{
        String raw=payload.toString();JSONObject wrapper=new JSONObject();
        wrapper.put("format","ritlog-backup").put("schema",1).put("createdAt",time)
            .put("sha256",sha(raw.getBytes(StandardCharsets.UTF_8))).put("payload",raw);
        byte[] bytes=wrapper.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>MAX_BYTES)throw new JSONException("Back-up is te groot.");
        return bytes;
    }
    static String string(JSONObject j,String key,int max)throws JSONException{
        Object value=j.opt(key);if(!(value instanceof String)||((String)value).length()>max)throw new JSONException("Ongeldige "+key);
        return (String)value;
    }
    static void number(JSONObject j,String key,double min,double max,boolean required)throws JSONException{
        if(!j.has(key)&&!required)return;
        Object obj=j.opt(key);if(!(obj instanceof Number))throw new JSONException("Ongeldig getal: "+key);
        double n=((Number)obj).doubleValue();if(!Double.isFinite(n)||n<min||n>max)throw new JSONException("Ongeldig getal: "+key);
    }
    static BackupData decode(byte[] bytes)throws IOException{
        try{
            if(bytes.length==0||bytes.length>MAX_BYTES)throw new IOException("Lege of te grote back-up.");
            JSONObject outer=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
            if(!"ritlog-backup".equals(outer.optString("format"))||outer.optInt("schema",-1)!=1)throw new IOException("Geen ondersteunde Ritlog-back-up.");
            long time=outer.getLong("createdAt");if(time<=0)throw new IOException("Ongeldige datum.");
            String raw=outer.getString("payload"),digest=outer.getString("sha256");
            if(!sha(raw.getBytes(StandardCharsets.UTF_8)).equals(digest))throw new IOException("Back-up is beschadigd.");
            JSONObject data=new JSONObject(raw);BackupData backup=new BackupData(data,time,sha(bytes));
            JSONObject s=backup.settings;
            string(s,"vehicleModel",60);string(s,"vehiclePlate",20);string(s,"initials",10);
            number(s,"odo",0,99999999,false);
            if(!(s.opt("odoExact") instanceof Boolean)||!(s.opt("darkMode") instanceof Boolean))throw new JSONException("Ongeldige instellingen.");
            Set<String> ids=new HashSet<>();
            if(backup.trips.length()>100000)throw new JSONException("Te veel ritten.");
            for(int i=0;i<backup.trips.length();i++){
                JSONObject t=backup.trips.getJSONObject(i);
                String id=string(t,"id",64);UUID.fromString(id);if(!ids.add(id))throw new JSONException("Dubbel ritnummer.");
                number(t,"start",1,4102444800000L,true);number(t,"end",1,4102444800000L,true);
                if(t.getLong("end")<t.getLong("start"))throw new JSONException("Ongeldige ritdatum");
                number(t,"meters",0,1e10,true);number(t,"lastFix",0,4102444800000L,true);
                number(t,"fromOdo",0,99999999,false);number(t,"toOdo",0,99999999,false);number(t,"privateKm",0,99999999,false);
                number(t,"startLat",-90,90,false);number(t,"endLat",-90,90,false);
                number(t,"startLon",-180,180,false);number(t,"endLon",-180,180,false);
                for(String k:new String[]{"fromStreet","fromCity","toStreet","toCity","initials"})string(t,k,4096);
                for(String k:new String[]{"estimated","incomplete","manual","reviewed"})if(!(t.opt(k) instanceof Boolean))throw new JSONException("Ongeldig ritveld.");
            }
            return backup;
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("Back-up is ongeldig of beschadigd.");}
    }
    static String plate(JSONObject s){return s.optString("vehiclePlate").replaceAll("[^A-Za-z0-9]","").toUpperCase(Locale.ROOT);}
    static JSONArray merge(JSONArray current,BackupData backup)throws JSONException{
        JSONArray merged=new JSONArray();Set<String> ids=new HashSet<>();
        for(int i=0;i<current.length();i++){
            JSONObject t=current.getJSONObject(i);ids.add(t.getString("id"));merged.put(t);
        }
        for(int i=0;i<backup.trips.length();i++){JSONObject t=backup.trips.getJSONObject(i);if(ids.add(t.getString("id")))merged.put(t);}
        return merged;
    }
}
