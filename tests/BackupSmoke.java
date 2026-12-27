package nl.ritlog.app;
import org.json.*;
import java.util.UUID;
import java.io.*;
public class BackupSmoke {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static JSONObject trip(String id,long start,String destination)throws Exception {
        return new JSONObject().put("id",id).put("start",start).put("end",start+1000).put("lastFix",start)
              .put("meters",1234).put("fromOdo",100).put("toOdo",101.234).put("privateKm",0)
              .put("fromStreet","Test Street").put("fromCity","Example").put("toStreet",destination).put("toCity","Sample")
              .put("initials","AB").put("estimated",true).put("incomplete",false).put("manual",false).put("reviewed",false);
    }
    static void reject(byte[] bytes,String m)throws Exception {
        try{BackupData.decode(bytes);}catch(IOException ok){return;}
        throw new AssertionError(m);
    }
    public static void main(String[] args)throws Exception{
        long at=System.currentTimeMillis();String id=UUID.randomUUID().toString();
        JSONObject settings=new JSONObject().put("vehicleModel","Example EV").put("vehiclePlate","AB-123-CD").put("initials","AB").put("odo",105.234).put("odoExact",false).put("darkMode",true);
        JSONObject t=trip(id,at,"Original"),other=trip(UUID.randomUUID().toString(),at+10000,"Second");
        JSONObject payload=new JSONObject().put("settings",settings).put("trips",new JSONArray().put(t).put(other));
        byte[] bytes=BackupData.encode(payload,at);BackupData b=BackupData.decode(bytes);
        check(b.trips.length()==2&&b.settings.optDouble("odo")==105.234,"full copy");
        check(BackupData.plate(b.settings).equals("AB123CD"),"plate normalization");
        JSONObject modified=trip(id,at,"Local edit");
        JSONArray merged=BackupData.merge(new JSONArray().put(modified),b);
        check(merged.length()==2&&"Local edit".equals(merged.getJSONObject(0).getString("toStreet")),"preserve local edits and avoid duplicates");
        check(BackupData.merge(merged,b).length()==2,"repeat restore idempotent");
        JSONObject wrapped=new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));wrapped.put("payload",wrapped.getString("payload").replace("Original","Corrupted"));
        reject(wrapped.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),"tampered payload");
        reject(java.util.Arrays.copyOf(bytes,bytes.length-6),"truncated backup");
        wrapped.put("schema",99);reject(wrapped.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),"future schema");
        payload.put("trips",new JSONArray().put(t).put(t));reject(BackupData.encode(payload,at),"duplicate trip ID in backup");
        payload.put("trips",new JSONArray().put(t));t.put("end",at-1);reject(BackupData.encode(payload,at),"invalid trip date");
        System.out.println("PASS: backup data round-trip, checksum, corrupt/truncated/duplicate rejection and non-destructive merge");
    }
}
