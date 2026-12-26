package nl.ritlog.app;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import java.util.Locale;
import java.text.NumberFormat;

/** A home-screen dashboard; all writes use the same validated trip/odometer operations. */
public final class RitlogWidget extends AppWidgetProvider {
    static final String OPEN_ODO="nl.ritlog.app.WIDGET_OPEN_ODO";
    private static final String PLUS="nl.ritlog.app.WIDGET_PLUS",MINUS="nl.ritlog.app.WIDGET_MINUS",
        RESUME="nl.ritlog.app.WIDGET_RESUME";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static boolean queued;
    private static String lastSnapshot="";
    static void scheduleRefresh(Context c){
        try{
            Context app=c.getApplicationContext();
            // Coalesce GPS/status updates and never let a widget fault affect recording.
            MAIN.post(()->{if(!queued){queued=true;MAIN.postDelayed(()->{queued=false;refresh(app);},300);}});
        }catch(RuntimeException|LinkageError ignored){}
    }
    static double currentOdo(Context c,Trip active){
        if(active!=null&&Trip.finite(active.fromOdo))return active.fromOdo+active.meters/1000.0;
        return Store.odo(c);
    }
    private static int id(Context c,String name){return c.getResources().getIdentifier(name,"id",c.getPackageName());}
    private static int layout(Context c,boolean dark){return c.getResources().getIdentifier(dark?"ritlog_widget_dark":"ritlog_widget_light","layout",c.getPackageName());}
    private static PendingIntent edit(Context c){
        Intent i=new Intent(c,MainActivity.class).setAction(OPEN_ODO).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c,801,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private static PendingIntent action(Context c,String action,Trip trip,boolean arm){
        Intent i=new Intent(c,RitlogWidget.class).setAction(action);
        if(trip!=null)i.setData(Uri.parse("ritlog://widget/"+Uri.encode(trip.id)+"/"+arm)).putExtra("trip_id",trip.id).putExtra("arm",arm);
        return PendingIntent.getBroadcast(c,action.equals(PLUS)?802:action.equals(MINUS)?803:804,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static void refresh(Context c){
        try{
            AppWidgetManager manager=AppWidgetManager.getInstance(c);
            if(manager==null)return;
            int[] widgets=manager.getAppWidgetIds(new ComponentName(c,RitlogWidget.class));
            if(widgets.length==0)return;
            Trip active=Store.active(c),target=active==null?Store.latest(c):active;
            double n=currentOdo(c,active);
            boolean dark=Store.prefs(c).getBoolean("darkMode",true);
            boolean armed=target!=null&&target.id.equals(Store.resumeId(c));
            String snapshot=java.util.Arrays.toString(widgets)+"|"+(Trip.finite(n)?Math.round(n):"unknown")+"|"+dark+"|"+(target==null?"none":target.id)+"|"+armed;
            if(snapshot.equals(lastSnapshot))return;
            RemoteViews v=new RemoteViews(c.getPackageName(),layout(c,dark));
            v.setTextViewText(id(c,"widget_odometer"),Trip.finite(n)?NumberFormat.getIntegerInstance(new Locale("nl","NL")).format(Math.round(n)):"—");
            v.setTextViewText(id(c,"widget_edit"),Trip.finite(n)?"Wijzigen":"Instellen");
            v.setOnClickPendingIntent(id(c,"widget_readout"),edit(c));
            v.setOnClickPendingIntent(id(c,"widget_plus"),Trip.finite(n)?action(c,PLUS,null,false):edit(c));
            v.setOnClickPendingIntent(id(c,"widget_minus"),Trip.finite(n)?action(c,MINUS,null,false):edit(c));
            int resume=id(c,"widget_resume");
            v.setTextViewText(resume,target==null?"Geen rit":armed?"Hervatten\nannuleren":"Hervat rit bij\nvolgend vertrek");
            v.setOnClickPendingIntent(resume,target==null?null:action(c,RESUME,target,!armed));
            if(target==null)v.setTextColor(resume,AppPalette.of(dark).muted);
            manager.updateAppWidget(widgets,v);lastSnapshot=snapshot;
        }catch(RuntimeException|LinkageError ignored){}
    }
    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] ids){
        lastSnapshot="";refresh(c);UpdateCheckJob.schedule(c);
    }
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager manager,int widgetId,Bundle options){lastSnapshot="";refresh(c);}
    @Override public void onReceive(Context c,Intent i){
        String action=i.getAction();
        if(!PLUS.equals(action)&&!MINUS.equals(action)&&!RESUME.equals(action)){super.onReceive(c,i);return;}
        try{
            if(PLUS.equals(action)||MINUS.equals(action)){
                double n=currentOdo(c,Store.active(c));
                if(!Trip.finite(n)){edit(c).send();return;}
                DriveService.setCurrentOdo(c,Math.max(0,Trip.whole(n)+(PLUS.equals(action)?1:-1)));
            }else{
                boolean arm=i.getBooleanExtra("arm",false);
                if(!DriveService.setResume(c,i.getStringExtra("trip_id"),arm))
                    Toast.makeText(c,"Deze rit is niet meer beschikbaar.",Toast.LENGTH_SHORT).show();
                else Toast.makeText(c,arm?"Rit wordt bij volgend vertrek hervat.":"Hervatten geannuleerd.",Toast.LENGTH_SHORT).show();
            }
        }catch(Exception|LinkageError e){Toast.makeText(c,e instanceof IllegalArgumentException?e.getMessage():"Open Ritlog om de kilometerstand te wijzigen.",Toast.LENGTH_SHORT).show();}
        finally{refresh(c);}
    }
}
