package nl.ritlog.app;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Private-folder backup with integrity verification and protection against another phone's copy. */
final class FolderBackup {
    static final String NAME="ritlog-backup.json", PREVIOUS="ritlog-backup-vorig.json";
    static final int REQUEST=96;
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final AtomicLong rev=new AtomicLong();
    private static volatile boolean queued=false;
    static String status(Context c){
        if(!FolderSync.linked(c))return "Koppel eerst je privémap via Excel.";
        if(!FolderSync.uri(c).equals(Store.prefs(c).getString("backup.folder",""))&&!Store.prefs(c).getString("backup.status","").startsWith("Back-up niet bijgewerkt"))return "Nog geen gecontroleerde back-up in deze map";
        return Store.prefs(c).getString("backup.status","Nog geen back-up gemaakt");
    }
    static void request(Context context){
        Context c=context.getApplicationContext();
        if(!FolderSync.linked(c))return;
        rev.incrementAndGet();Store.prefs(c).edit().putBoolean("backup.dirty",true).apply();
        retry(c,null,true);
    }
    static void retry(Context context,Runnable done,boolean force){
        Context c=context.getApplicationContext();
        if(!FolderSync.linked(c)){if(done!=null)done.run();return;}
        synchronized(FolderBackup.class){
            if(!queued&&(force||Store.prefs(c).getBoolean("backup.dirty",true)||!FolderSync.uri(c).equals(Store.prefs(c).getString("backup.folder","")))){
                // Periodic jobs retry offline failures; requests run immediately.
                long last=Store.prefs(c).getLong("backup.attempt",0);
                if(force||System.currentTimeMillis()-last>120000){
                    queued=true;
                    queue.execute(()->{
                        long before=rev.get();
                        try{sync(c);}finally{
                            synchronized(FolderBackup.class){queued=false;}
                            if(rev.get()!=before)retry(c,null,true);
                        }
                    });
                }
            }
            if(done!=null)queue.execute(done);
        }
    }
    static String error(Exception e){
        return e instanceof IOException&&e.getMessage()!=null?e.getMessage():"Controleer toegang tot de gekozen map of het bestand.";
    }
    static void status(Context c,String message,boolean dirty){
        Store.prefs(c).edit().putString("backup.status",message).putBoolean("backup.dirty",dirty).apply();Store.changed(c);
    }
    static Uri find(Context c,Uri tree,String name)throws IOException{
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        Uri found=null;
        try(Cursor cur=c.getContentResolver().query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME},null,null,null)){
            if(cur==null)throw new IOException("Map kan niet gelezen worden.");
            while(cur.moveToNext())if(name.equals(cur.getString(1))){
                if(found!=null)throw new IOException("Meerdere back-upbestanden met dezelfde naam.");
                found=DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0));
            }
        }
        return found;
    }
    static Uri create(Context c,Uri tree,String name)throws IOException{
        Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        Uri result=DocumentsContract.createDocument(c.getContentResolver(),parent,"application/json",name);
        if(result==null)throw new IOException("Bestand aanmaken niet mogelijk.");
        return result;
    }
    static byte[] read(Context c,Uri u)throws IOException{return BackupData.read(c.getContentResolver().openInputStream(u));}
    static void write(Context c,Uri u,byte[] bytes)throws IOException{
        try(OutputStream out=c.getContentResolver().openOutputStream(u,"wt")){
            if(out==null)throw new IOException("Geen schrijftoegang.");
            out.write(bytes);out.flush();
        }
        if(!BackupData.sha(bytes).equals(BackupData.sha(read(c,u))))throw new IOException("Back-up kon niet worden gecontroleerd.");
    }
    static void checkFolder(Context c,String tree)throws IOException{
        if(!tree.equals(FolderSync.uri(c)))throw new IOException("Map gewijzigd.");
    }
    static void sync(Context c){
        long revision=rev.get();
        if(!FolderSync.linked(c))return;
        SharedPreferences p=Store.prefs(c);String selected=FolderSync.uri(c);
        p.edit().putLong("backup.attempt",System.currentTimeMillis()).apply();
        try{
            org.json.JSONObject data=Store.backupPayload(c);
            if(data==null)return;
            byte[] bytes=BackupData.encode(data,System.currentTimeMillis());
            BackupData next=BackupData.decode(bytes);
            // Do not touch the cloud if permissions or the selected folder have changed.
            checkFolder(c,selected);Uri tree=Uri.parse(selected);Uri doc=find(c,tree,NAME);
            String expected=selected.equals(p.getString("backup.folder",""))?p.getString("backup.remoteHash",""):"";
            String imported=p.getString("backup.importedHash","");
            String pending=selected.equals(p.getString("backup.pendingFolder",""))?p.getString("backup.pendingUri",""):"";
            String pendingHash=p.getString("backup.pendingHash","");
            String previousPending=selected.equals(p.getString("backup.previousPendingFolder",""))?p.getString("backup.previousPendingUri",""):"";
            if(doc!=null){
                byte[] old=read(c,doc);String oldHash=BackupData.sha(old);
                BackupData oldData=null;try{oldData=BackupData.decode(old);}catch(IOException ignored){}
                boolean owned=oldHash.equals(expected)||oldHash.equals(imported);
                boolean pendingOwn=doc.toString().equals(pending);
                if(oldData==null){
                    // Recover interrupted writes only for a file created/touched by this installation.
                    if(!pendingOwn)throw new IOException("Bestaande back-up beschadigd. Kies eerst een geldige back-up.");
                }else if(!owned&&!(pendingOwn&&oldHash.equals(pendingHash))){
                    throw new IOException("Bestaande back-up gevonden. Herstel deze eerst; niet overschreven.");
                }
                if(oldData!=null&&oldData.payload.toString().equals(next.payload.toString())){
                    finish(c,selected,oldHash,revision);return;
                }
                // Keep the last valid copy before replacing the primary file.
                if(oldData!=null){
                    checkFolder(c,selected);Uri prev=find(c,tree,PREVIOUS);
                    if(prev==null){
                        prev=create(c,tree,PREVIOUS);
                    }else{
                        byte[] previous=read(c,prev);
                        BackupData previousData=null;try{previousData=BackupData.decode(previous);}catch(IOException ignored){}
                        String priorHash=BackupData.sha(previous);
                        String known=selected.equals(p.getString("backup.folder",""))?p.getString("backup.previousHash",""):"";
                        if(!priorHash.equals(known)&&!priorHash.equals(oldHash)&&!prev.toString().equals(previousPending)
                                &&!(previousData!=null&&BackupData.plate(previousData.settings).equals(BackupData.plate(oldData.settings))&&previousData.createdAt<=oldData.createdAt))
                            throw new IOException("Onbekende vorige back-up; niet overschreven.");
                    }
                    p.edit().putString("backup.previousPendingFolder",selected).putString("backup.previousPendingUri",prev.toString()).commit();
                    write(c,prev,old);
                    p.edit().putString("backup.previousHash",oldHash).remove("backup.previousPendingFolder").remove("backup.previousPendingUri").commit();
                }
            }else{
                checkFolder(c,selected);doc=create(c,tree,NAME);
            }
            checkFolder(c,selected);
            // A failed write is retried only against the exact document and expected data.
            p.edit().putString("backup.pendingFolder",selected).putString("backup.pendingUri",doc.toString()).putString("backup.pendingHash",next.hash).commit();
            write(c,doc,bytes);
            finish(c,selected,next.hash,revision);
        }catch(Exception e){status(c,"Back-up niet bijgewerkt · "+error(e),true);}
    }
    static void finish(Context c,String selected,String hash,long revision){
        if(!selected.equals(FolderSync.uri(c)))return;
        Store.prefs(c).edit().putString("backup.folder",selected).putString("backup.remoteHash",hash)
            .remove("backup.pendingFolder").remove("backup.pendingUri").remove("backup.pendingHash").remove("backup.importedHash").commit();
        status(c,"Back-up opgeslagen · "+Trip.format(System.currentTimeMillis(),"dd-MM HH:mm"),rev.get()!=revision);
    }
    static void choose(MainActivity a){
        if(Store.active(a)!=null){a.toast("Rond eerst de lopende rit af.");return;}
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{a.startActivityForResult(i,REQUEST);}catch(Exception e){a.toast("Geen bestandskiezer beschikbaar.");}
    }
    static void handle(MainActivity a,int res,Intent data){
        if(res!=Activity.RESULT_OK||data==null||data.getData()==null)return;
        final Uri u=data.getData();a.toast("Back-up wordt gecontroleerd");
        queue.execute(()->{
            try{
                BackupData b=BackupData.decode(read(a,u));
                main.post(()->{
                    if(a.isDestroyed()||a.isFinishing())return;
                    String info=b.trips.length()+" ritten · "+Trip.format(b.createdAt,"dd-MM-yyyy HH:mm")+"\n"+b.settings.optString("vehicleModel")+" · "+b.settings.optString("vehiclePlate");
                    a.popupConfirm("Back-up herstellen?",info+"\n\nOntbrekende ritten worden toegevoegd. Bestaande ritten en instellingen worden niet overschreven als je al ritten hebt. Op een lege installatie worden ook voertuig, kilometerstand en thema hersteld.","Herstellen",()->restore(a,b));
                });
            }catch(Exception e){main.post(()->{if(!a.isDestroyed())a.toast("Herstellen mislukt: "+error(e));});}
        });
    }
    static void restore(MainActivity a,BackupData b){
        Context c=a.getApplicationContext();
        queue.execute(()->{
            try{
                int added=Store.restoreBackup(c,b);
                // Only an explicitly verified and restored file can be adopted in a linked folder.
                Store.prefs(c).edit().putString("backup.importedHash",b.hash).putBoolean("backup.dirty",true).commit();
                ExportManager.refreshAll(c,Trip.format(System.currentTimeMillis(),"yyyy-MM"));
                request(c);
                main.post(()->{if(!a.isDestroyed()&&!a.isFinishing()){a.toast(added+" ritten toegevoegd. Controleer auto en mapkoppeling.");if(a.dark!=Store.prefs(c).getBoolean("darkMode",true))a.recreate();else a.updateUI(true);}});
            }catch(Exception e){main.post(()->{if(!a.isDestroyed())a.toast("Herstellen mislukt: "+error(e));});}
        });
    }
}
