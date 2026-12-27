package nl.ritlog.app;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.*;

final class FolderSync {
    static final int REQUEST=94;
    static String uri(Context c){return Store.prefs(c).getString("tree.uri","");}
    static boolean linked(Context c){return !uri(c).isEmpty();}
    static String title(Context c){return Store.prefs(c).getString("tree.title","Gekoppelde map");}
    static void choose(MainActivity a){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        new android.app.AlertDialog.Builder(a).setTitle("Kies een privémap").setMessage("Kies Rittenstaat in Google Drive als de Android-mapkiezer dit aanbiedt. Anders kun je lokaal opslaan. Alleen de gekozen map krijgt schrijfpermissie.").setNegativeButton("Annuleren",null).setPositiveButton("Map kiezen",(d,w)->{try{a.startActivityForResult(i,REQUEST);}catch(Exception e){a.toast("Mapkiezer niet beschikbaar.");}}).show();
    }
    static void handle(MainActivity a,int res,Intent data){
        if(res!=android.app.Activity.RESULT_OK||data==null||data.getData()==null)return;
        Uri u=data.getData();
        try{
            int flags=data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if((flags&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION))!=(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION))throw new IOException("Geen lees- en schrijftoegang");
            a.getContentResolver().takePersistableUriPermission(u,flags);
            Uri doc=DocumentsContract.buildDocumentUriUsingTree(u,DocumentsContract.getTreeDocumentId(u));String label="Gekoppelde map";
            try(Cursor c=a.getContentResolver().query(doc,new String[]{Document.COLUMN_DISPLAY_NAME,Document.COLUMN_FLAGS},null,null,null)){
                if(c!=null&&c.moveToFirst()){label=c.getString(0);if((c.getLong(1)&Document.FLAG_DIR_SUPPORTS_CREATE)==0)throw new IOException("Deze map ondersteunt geen bestand aanmaken");}
            }
            String previous=uri(a);
            android.content.SharedPreferences.Editor ed=Store.prefs(a).edit().putString("tree.uri",u.toString()).putString("tree.title",label);
            if(!u.toString().equals(previous))for(String k:Store.prefs(a).getAll().keySet())if(k.startsWith("tree.file."))ed.remove(k);
            ed.commit();FolderBackup.request(a);DriveSyncJob.schedule(a);ExportManager.refreshAll(a,Trip.format(System.currentTimeMillis(),"yyyy-MM"));Store.changed(a);
        }catch(Exception e){a.toast("Koppelen van de map mislukt: "+e.getMessage());}
    }
    static void unlink(Context c){
        android.content.SharedPreferences.Editor ed=Store.prefs(c).edit().remove("tree.uri").remove("tree.title");
        for(String k:Store.prefs(c).getAll().keySet())if(k.startsWith("tree.file."))ed.remove(k);
        ed.commit();if(!DriveCloud.linked(c))DriveSyncJob.cancel(c);Store.changed(c);
    }
    static void upload(Context c,String month,File f)throws IOException{
        Uri tree=Uri.parse(uri(c));String id=DocumentsContract.getTreeDocumentId(tree),monthName=ExportManager.filename(month);
        Uri dir=DocumentsContract.buildDocumentUriUsingTree(tree,id),children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
        Uri match=null;int count=0;boolean foundStored=false;String stored=Store.prefs(c).getString("tree.file."+month,"");
        try(Cursor cur=c.getContentResolver().query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME},null,null,null)){
            if(cur==null)throw new IOException("Deze opslagprovider kan de map niet lezen");
            while(cur.moveToNext())if(monthName.equals(cur.getString(1))){
                Uri child=DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0));count++;
                if(child.toString().equals(stored)){match=child;foundStored=true;}
                else if(match==null)match=child;
            }
        }
        if(count>1)throw new IOException("Meerdere maandbestanden in de map gevonden; controleer de map");
        if(match!=null&&!foundStored){
            try(InputStream remote=c.getContentResolver().openInputStream(match);InputStream local=new FileInputStream(f)){
                if(remote==null||!same(remote,local))throw new IOException("Er bestaat al een afwijkend maandbestand; niet overschreven");
            }
            Store.prefs(c).edit().putString("tree.file."+month,match.toString()).commit();
            return;
        }
        if(match==null){
            match=DocumentsContract.createDocument(c.getContentResolver(),dir,ExportManager.MIME,monthName);
            if(match==null)throw new IOException("De opslagprovider kan geen bestand aanmaken");
            Store.prefs(c).edit().putString("tree.file."+month,match.toString()).commit();
        }
        try(InputStream in=new FileInputStream(f);OutputStream out=c.getContentResolver().openOutputStream(match,"wt")){
            if(out==null)throw new IOException("Geen schrijftoegang tot maandbestand");byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
        }
    }
    static boolean same(InputStream a,InputStream b)throws IOException{
        byte[] left=new byte[8192],right=new byte[8192];
        for(;;){int n=readBlock(a,left),m=readBlock(b,right);if(n!=m)return false;if(n==0)return true;
            for(int i=0;i<n;i++)if(left[i]!=right[i])return false;
        }
    }
    static int readBlock(InputStream in,byte[] buf)throws IOException{
        int pos=0,n;while(pos<buf.length&&(n=in.read(buf,pos,buf.length-pos))>0)pos+=n;return pos;
    }
}
