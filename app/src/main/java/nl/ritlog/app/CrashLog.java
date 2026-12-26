package nl.ritlog.app;

import android.content.Context;
import android.os.Build;
import android.util.Log;
import java.io.PrintWriter;
import java.io.StringWriter;

// Keep diagnostics on the phone. No upload or analytics.
final class CrashLog {
    private static boolean installed;
    static synchronized void install(Context context){
        if(installed)return;
        Context c=context.getApplicationContext();
        Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        if(previous==null)return;
        Thread.setDefaultUncaughtExceptionHandler((thread,error)->{
            try{record(c,"Onverwachte fout · "+thread.getName(),error);}catch(Throwable ignored){}
            previous.uncaughtException(thread,error);
        });
        installed=true;
    }
    static void record(Context c,String where,Throwable e){
        Log.e("Ritlog",where,e);
        try{
            StringWriter sw=new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            String stack=sw.toString();
            String report="Ritlog 2.0.0 · Android "+Build.VERSION.RELEASE+" · "+where+"\n"+stack.substring(0,Math.min(stack.length(),8000));
            c.getSharedPreferences("diagnostics",Context.MODE_PRIVATE).edit().putString("lastError",report).commit();
        }catch(Exception ignored){}
    }
    static String last(Context c){return c.getSharedPreferences("diagnostics",Context.MODE_PRIVATE).getString("lastError","");}
    static void status(Context c,String message,Throwable e){
        if(e!=null)record(c,message,e);
        try{Store.prefs(c).edit().putString("error",message).apply();Store.changed(c);}catch(Exception ignored){}
    }
}
