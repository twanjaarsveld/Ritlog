package nl.ritlog.app;

import android.accounts.Account;
import android.app.*;
import android.content.*;
import android.os.*;
import com.google.android.gms.auth.api.identity.*;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Tasks;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

final class DriveCloud {
    static final String SCOPE="https://www.googleapis.com/auth/drive.file";
    static final String FOLDER_TYPE="application/vnd.google-apps.folder";
    static final String API="https://www.googleapis.com/drive/v3";
    static final String UPLOAD="https://www.googleapis.com/upload/drive/v3";
    // No personal Drive folder is embedded in the distributable app. An absent
    // Picker selection must fail the folder-ID validation below.
    static final String PREFERRED_FOLDER="*";
    static final int CONNECT_REQUEST=93;
    static final ExecutorService connectWorker=Executors.newSingleThreadExecutor();
    static boolean linked(Context c){return !Store.prefs(c).getString("drive.folder","").isEmpty()&&!Store.prefs(c).getString("drive.email","").isEmpty();}
    static String account(Context c){return Store.prefs(c).getString("drive.email","");}
    static String folder(Context c){return Store.prefs(c).getString("drive.folder","");}
    static String folderName(Context c){return Store.prefs(c).getString("drive.folderName","Rittenstaat");}
    static String setupStatus(Context c){return Store.prefs(c).getString("drive.setup","Google Drive nog niet gekoppeld");}
    static void state(Context c,String m){Store.prefs(c).edit().putString("drive.setup",m).apply();Store.changed(c);}

    // Official Google Identity Services authorization; no password or refresh token is stored by Ritlog.
    static AuthorizationRequest.Builder base(){
        return AuthorizationRequest.builder().setRequestedScopes(Collections.singletonList(new Scope(SCOPE))).setOptOutIncludingGrantedScopes(true);
    }
    static void connect(MainActivity a){
        state(a,"Google-account koppelen…");
        AuthorizationRequest request=base()
            .setPrompt(AuthorizationRequest.Prompt.CONSENT|AuthorizationRequest.Prompt.SELECT_ACCOUNT)
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_OAUTH_TRIGGER,"true")
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_ALLOW_MULTIPLE,"false")
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_MIMETYPES,FOLDER_TYPE)
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_ALLOW_FOLDER_SELECTION,"true")
            .build();
        try{
            Identity.getAuthorizationClient(a).authorize(request).addOnSuccessListener(a,r->{
                if(r.hasResolution()){
                    try{a.startIntentSenderForResult(r.getPendingIntent().getIntentSender(),CONNECT_REQUEST,null,0,0,0);}
                    catch(Exception e){state(a,"Google-autorisatie kon niet worden geopend");a.toast("Google-autorisatie kon niet worden geopend.");}
                }else accept(a,r);
            }).addOnFailureListener(a,e->{
                state(a,"Google-koppeling mislukt: "+safeError(e));
                a.toast("Google-koppeling mislukt. Controleer appregistratie en Google Play-services.");
            });
        }catch(Exception e){state(a,"Google Play-services niet beschikbaar");a.toast("Google Play-services niet beschikbaar.");}
    }
    static void handleResult(MainActivity a,int code,Intent data){
        if(code!=Activity.RESULT_OK||data==null){state(a,"Google-koppeling geannuleerd");return;}
        try{accept(a,Identity.getAuthorizationClient(a).getAuthorizationResultFromIntent(data));}
        catch(Exception e){state(a,"Google-koppeling mislukt: "+safeError(e));}
    }
    static String safeError(Exception e){
        if(e instanceof IOException&&e.getMessage()!=null)return e.getMessage();
        if(e instanceof com.google.android.gms.common.api.ApiException)
            return "Google-fout "+((com.google.android.gms.common.api.ApiException)e).getStatusCode();
        return "controleer internet en Google-appregistratie";
    }
    static void accept(MainActivity a,AuthorizationResult r){
        if(r.getAccessToken()==null||r.getGrantedScopes()==null||!r.getGrantedScopes().contains(SCOPE)){state(a,"Geen Drive-toestemming ontvangen");return;}
        final String access=r.getAccessToken();final Bundle p=r.getTokenResponseParams();
        String selected=p==null?"":p.getString("picked_file_ids","");
        final String picked=selected==null?"":selected.trim();
        final Context c=a.getApplicationContext();
        connectWorker.execute(()->{
            try{
                JSONObject account=about(access);String email=account.getString("emailAddress"),permissionId=account.getString("permissionId");
                String id=picked.contains(",")?picked.split(",")[0].trim():picked;
                if(id.isEmpty())id=PREFERRED_FOLDER;
                if(!id.matches("[A-Za-z0-9_-]+"))throw new IOException("Geen geldige map geselecteerd");
                JSONObject folder;
                try{folder=get(access,id,"id,name,mimeType,trashed,ownedByMe,shared,capabilities(canAddChildren)");}
                catch(IOException ex){throw new IOException("Kies de map Rittenstaat in de Google-bestandskiezer");}
                if(!FOLDER_TYPE.equals(folder.optString("mimeType"))||folder.optBoolean("trashed")||folder.optBoolean("shared")||!folder.optBoolean("ownedByMe")||folder.optJSONObject("capabilities")==null||!folder.optJSONObject("capabilities").optBoolean("canAddChildren"))
                    throw new IOException("Kies een privémap in je eigen Drive");
                final String folderId=folder.getString("id"),name=folder.getString("name");
                a.runOnUiThread(()->{
                    if(a.isFinishing())return;
                    new AlertDialog.Builder(a).setTitle("Automatische Drive-sync inschakelen?")
                        .setMessage("Google-account: "+email+"\nMap: "+name+"\n\nJe lokale ritten worden vanaf nu automatisch per maand als Excel-bestand in deze map opgeslagen. De app bewerkt alleen eigen maandbestanden.")
                        .setNegativeButton("Annuleren",(d,w)->state(c,"Google-koppeling geannuleerd"))
                        .setPositiveButton("Koppelen",(d,w)->{
                            String old=Store.prefs(c).getString("drive.lastFolder",folder(c));boolean same=old.equals(folderId)&&Store.prefs(c).getString("drive.lastEmail",account(c)).equals(email);
                            if(FolderSync.linked(c))FolderSync.unlink(c);
                            android.content.SharedPreferences.Editor ed=Store.prefs(c).edit().putString("drive.folder",folderId).putString("drive.lastFolder",folderId).putString("drive.folderName",name).putString("drive.email",email).putString("drive.lastEmail",email).putString("drive.permissionId",permissionId).putString("drive.setup","Verbonden met "+email);
                            if(!same)for(String k:Store.prefs(c).getAll().keySet())if(k.startsWith("drive.file.")||k.startsWith("drive.hash."))ed.remove(k);
                            ed.commit();DriveSyncJob.schedule(c);
                            ExportManager.refreshAll(c,Trip.format(System.currentTimeMillis(),"yyyy-MM"));Store.changed(c);
                        }).show();
                });
            }catch(Exception e){state(c,"Google-koppeling mislukt: "+safeError(e));}
        });
    }
    static void disconnect(Context c){
        android.content.SharedPreferences.Editor ed=Store.prefs(c).edit().remove("drive.folder").remove("drive.folderName").remove("drive.email").remove("drive.permissionId").putString("drive.setup","Google Drive ontkoppeld");
        ed.commit();if(!FolderSync.linked(c))DriveSyncJob.cancel(c);Store.changed(c);
    }
    static String token(Context c)throws Exception{
        String email=account(c);
        if(email.isEmpty())throw new IOException("Koppel Google Drive opnieuw");
        AuthorizationRequest request=base().setAccount(new Account(email,"com.google")).build();
        AuthorizationResult r=Tasks.await(Identity.getAuthorizationClient(c).authorize(request),30,TimeUnit.SECONDS);
        if(r.hasResolution()||r.getAccessToken()==null||r.getGrantedScopes()==null||!r.getGrantedScopes().contains(SCOPE))
            throw new IOException("Google-toestemming verlopen; open Ritlog en koppel opnieuw");
        return r.getAccessToken();
    }
    static JSONObject about(String token)throws Exception{
        return request(token,"GET",API+"/about?fields=user(emailAddress,permissionId)",null,null).getJSONObject("user");
    }
    static JSONObject get(String token,String id,String fields)throws IOException{
        try{return request(token,"GET",API+"/files/"+id+"?fields="+encode(fields),null,null);}
        catch(Exception e){if(e instanceof IOException)throw (IOException)e;throw new IOException("Drive-map niet bereikbaar");}
    }
    static String encode(String v)throws Exception{return URLEncoder.encode(v,"UTF-8");}
    static String hexdigest(File f)throws Exception{
        MessageDigest md=MessageDigest.getInstance("MD5");try(InputStream in=new FileInputStream(f)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}
        StringBuilder res=new StringBuilder();for(byte b:md.digest())res.append(String.format(Locale.US,"%02x",b&255));return res.toString();
    }
    static JSONObject request(String token,String method,String url,byte[] body,String type)throws Exception{
        URL u=new URL(url);if(!u.getProtocol().equals("https")||!u.getHost().equals("www.googleapis.com"))throw new IOException("Ongeldige Drive-verbinding");
        HttpURLConnection conn=(HttpURLConnection)u.openConnection();
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(20000);conn.setReadTimeout(30000);if("PATCH".equals(method)){conn.setRequestMethod("POST");conn.setRequestProperty("X-HTTP-Method-Override","PATCH");}else conn.setRequestMethod(method);
        conn.setRequestProperty("Authorization","Bearer "+token);conn.setRequestProperty("Accept","application/json");
        try{
            if(body!=null){conn.setDoOutput(true);conn.setRequestProperty("Content-Type",type);conn.setFixedLengthStreamingMode(body.length);try(OutputStream out=conn.getOutputStream()){out.write(body);}}
            int code=conn.getResponseCode();
            if(code==401)throw new IOException("Google-toegang verlopen; probeer opnieuw");
            if(code==403)throw new IOException("Google weigert toegang tot deze map of dit bestand");
            if(code==404)throw new IOException("Google-map of bestand niet gevonden");
            if(code==412)throw new IOException("Google-bestand is gewijzigd; controleer Drive");
            if(code>=300||code<200)throw new IOException("Google Drive antwoordcode "+code);
            try(InputStream in=conn.getInputStream()){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>1000000)throw new IOException("Onverwacht groot Google-antwoord");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));}
        }finally{conn.disconnect();}
    }
    static String findMonth(String token,String folder,String month)throws Exception{
        String name=ExportManager.filename(month);
        String query="'"+folder+"' in parents and trashed = false and name = '"+name+"'";
        JSONArray a=request(token,"GET",API+"/files?q="+encode(query)+"&fields="+encode("files(id,name,md5Checksum,appProperties),nextPageToken")+"&pageSize=100",null,null).getJSONArray("files");
        if(a.length()>1)throw new IOException("Meerdere maandbestanden gevonden; controleer Drive");
        if(a.length()==0)return "";
        JSONObject f=a.getJSONObject(0),props=f.optJSONObject("appProperties");
        if(props==null||!month.equals(props.optString("ritlogMonth")))throw new IOException("Bestaand maandbestand is niet van Ritlog; niet overschreven");
        return f.getString("id");
    }
    static void upload(Context c,String month,File f)throws Exception{
        if(!month.matches("[0-9]{4}-(0[1-9]|1[0-2])"))throw new IOException("Ongeldige maand");
        if(f.length()>20*1024*1024)throw new IOException("Maandbestand is te groot");
        final String target=folder(c),accountId=Store.prefs(c).getString("drive.permissionId","");
        String token=token(c);
        if(!about(token).getString("permissionId").equals(accountId)||!target.equals(folder(c)))throw new IOException("Google-account of map gewijzigd; koppel opnieuw");
        JSONObject destination=get(token,target,"id,mimeType,trashed,shared,ownedByMe,capabilities(canAddChildren)");
        if(destination.optBoolean("shared")||destination.optBoolean("trashed")||!destination.optBoolean("ownedByMe")||!FOLDER_TYPE.equals(destination.optString("mimeType"))||(destination.optJSONObject("capabilities")==null||!destination.optJSONObject("capabilities").optBoolean("canAddChildren")))throw new IOException("De gekozen Drive-map is niet meer privé of schrijfbaar");
        String id=findMonth(token,target,month),hash=hexdigest(f);
        String lastHash=Store.prefs(c).getString("drive.hash."+month,"");
        if(!id.isEmpty()){
            JSONObject remote=get(token,id,"id,md5Checksum,parents,appProperties,trashed");
            String remoteHash=remote.optString("md5Checksum","");
            if(remoteHash.equals(hash)){Store.prefs(c).edit().putString("drive.file."+month,id).putString("drive.hash."+month,hash).commit();return;}
            if((lastHash.isEmpty()||!lastHash.equals(remoteHash)))throw new IOException("Maandbestand is buiten Ritlog gewijzigd of van een andere installatie; niet overschreven");
        }
        // Reconfirm current destination right before the write.
        if(!target.equals(folder(c))||!accountId.equals(Store.prefs(c).getString("drive.permissionId","")))throw new IOException("Drive-koppeling gewijzigd");
        byte[] file=read(f);
        JSONObject result;
        if(id.isEmpty()){
            JSONObject meta=new JSONObject().put("name",ExportManager.filename(month)).put("mimeType",ExportManager.MIME).put("parents",new JSONArray().put(target)).put("appProperties",new JSONObject().put("ritlogMonth",month));
            String boundary="ritlog_"+UUID.randomUUID().toString().replace("-","");
            ByteArrayOutputStream body=new ByteArrayOutputStream();
            body.write(("--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+meta.toString()+"\r\n--"+boundary+"\r\nContent-Type: "+ExportManager.MIME+"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(file);body.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
            result=request(token,"POST",UPLOAD+"/files?uploadType=multipart&fields=id,md5Checksum",body.toByteArray(),"multipart/related; boundary="+boundary);
        }else{
            // Drive media update via PATCH; request() uses HTTP method override for Android compatibility.
            result=request(token,"PATCH",UPLOAD+"/files/"+id+"?uploadType=media&fields=id,md5Checksum",file,ExportManager.MIME);
        }
        if(!hash.equals(result.optString("md5Checksum","")))throw new IOException("Drive heeft de Excel-inhoud niet bevestigd");
        Store.prefs(c).edit().putString("drive.file."+month,result.getString("id")).putString("drive.hash."+month,hash).commit();
    }
    static byte[] read(File file)throws IOException{try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}}
}
