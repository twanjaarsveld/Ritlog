package nl.ritlog.app;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.time.YearMonth;

public final class MainActivity extends Activity {
    static volatile boolean visible;
    boolean dark;
    AppPalette palette;
    int INK,MUTED,TEAL,BG,SURFACE,LINE,ORANGE;
    void readTheme(){
        dark=Store.prefs(this).getBoolean("darkMode",true);
        palette=AppPalette.of(dark);
        INK=palette.ink;MUTED=palette.muted;TEAL=palette.accent;BG=palette.bg;SURFACE=palette.surface;LINE=palette.line;ORANGE=palette.warning;
        // Set the dark platform theme before constructing any Activity views or native dialogs.
        setTheme(dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
    }
    void applyWindowTheme(){SystemBars.apply(getWindow(),BG,dark);}
    static final int PERMS=12,BACKGROUND=13,CREATE=22;
    final Handler handler=new Handler(Looper.getMainLooper());
    String month=Trip.format(System.currentTimeMillis(),"yyyy-MM"),pendingAction="",pendingMonth="";
    String signature="";LinearLayout root,body;ScrollView scroll;TextView liveTitle,liveSub,liveKm,odoValue,odoHint,odoMinus,odoPlus,odoEdit;
    final BroadcastReceiver changes=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){handler.removeCallbacks(update);handler.postDelayed(update,180);}};
    final Runnable update=()->{if(!isFinishing())updateUI(false);};
    @Override public void onCreate(Bundle b){
        CrashLog.install(this);readTheme();super.onCreate(b);if(b!=null){month=b.getString("month",month);pendingMonth=b.getString("pendingMonth","");pendingAction=b.getString("pendingAction","");}
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());view.setPadding(a.left,a.top,a.right,a.bottom);}
            else view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;
        });
        setContentView(root);applyWindowTheme();root.requestApplyInsets();
        if(Build.VERSION.SDK_INT>=33)registerReceiver(changes,new IntentFilter(Store.CHANGE),Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changes,new IntentFilter(Store.CHANGE));
        updateUI(true);
        try{RitlogWidget.scheduleRefresh(this);openWidgetOdo(getIntent());}catch(RuntimeException|LinkageError e){CrashLog.record(this,"Widget initialiseren",e);}
        // Regenerate existing monthly exports once; the source trip database is unchanged.
        if(Store.vehicleSet(this)&&!Store.prefs(this).getBoolean("wholeKmExportV1",false)){
            ExportManager.refreshAll(this,Trip.format(System.currentTimeMillis(),"yyyy-MM"));
            Store.prefs(this).edit().putBoolean("wholeKmExportV1",true).commit();
        }
        
    }
    @Override protected void onResume(){
        super.onResume();visible=true;updateUI(true);
        try{RitlogWidget.scheduleRefresh(this);UpdateCheckJob.check(this,false);}catch(RuntimeException|LinkageError e){CrashLog.record(this,"Widget of updatecontrole initialiseren",e);}
        // Let the first screen render before doing any background checks.
        handler.postDelayed(()->{
            if(!visible||isFinishing()||isDestroyed())return;
            try{ExportManager.retryPending(this);FolderBackup.retry(this,null,false);}catch(RuntimeException|LinkageError e){CrashLog.status(this,"Synchronisatie kon niet starten.",e);}
            CarProbe.check(this,null);
        },350);
    }
    void openWidgetOdo(Intent i){
        if(i==null||!RitlogWidget.OPEN_ODO.equals(i.getAction()))return;
        i.setAction(Intent.ACTION_MAIN);
        handler.post(()->{if(!isFinishing()&&!isDestroyed())editOdo();});
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);openWidgetOdo(i);}
    @Override protected void onPause(){visible=false;super.onPause();}

    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("month",month);b.putString("pendingMonth",pendingMonth);b.putString("pendingAction",pendingAction);}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);try{unregisterReceiver(changes);}catch(Exception ignored){}super.onDestroy();}
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    GradientDrawable border(int color,int radius,int stroke){GradientDrawable d=shape(color,radius);d.setStroke(dp(1),stroke);return d;}
    GradientDrawable depth(int top,int bottom,int radius){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{top,bottom});
        d.setCornerRadius(dp(radius));d.setStroke(dp(1),LINE);return d;
    }
    android.graphics.drawable.RippleDrawable feedback(GradientDrawable background,int radius){
        int ripple=dark?0x24FFFFFF:0x16000000;
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ripple),background,shape(Color.WHITE,radius));
    }
    TextView txt(String text,float sp,int color,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextSize(sp);t.setTextColor(color);t.setIncludeFontPadding(true);
        if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;
    }
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void gap(LinearLayout l,int n){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(n)));}
    void add(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    void weight(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    void horizontal(LinearLayout l,int n){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(dp(n),1));}
    TextView button(String text,boolean primary,Runnable action){
        TextView t=txt(text,14,primary?palette.onPrimary:INK,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(10),dp(9),dp(10),dp(9));t.setMinHeight(dp(46));
        t.setBackground(feedback(primary?shape(palette.primary,9):border(SURFACE,9,LINE),9));t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->{try{action.run();}catch(RuntimeException|LinkageError e){CrashLog.status(this,"Actie kon niet worden uitgevoerd.",e);toast("Actie mislukt. Bekijk foutdetails.");}});return t;
    }
    LinearLayout card(LinearLayout parent){LinearLayout c=column();c.setBackground(border(SURFACE,12,LINE));c.setPadding(dp(13),dp(13),dp(13),dp(13));add(parent,c);return c;}
    void line(LinearLayout l){View v=new View(this);v.setBackgroundColor(LINE);l.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    TextView quietButton(String label,Runnable action){
        TextView t=button(label,false,action);t.setBackground(feedback(shape(Color.TRANSPARENT,8),8));t.setTextSize(13);t.setPadding(dp(6),dp(4),dp(6),dp(4));t.setMinHeight(dp(44));return t;
    }
    TextView compactAction(String label,String description,Runnable action){
        TextView t=button(label,false,action);
        // Keep a full 44dp target with a visually lower 36dp outlined surface.
        t.setBackground(new android.graphics.drawable.InsetDrawable(feedback(border(SURFACE,8,LINE),8),0,dp(4),0,dp(4)));
        t.setMinHeight(dp(44));t.setPadding(dp(6),0,dp(6),0);
        t.setIncludeFontPadding(false);t.setSingleLine(true);t.setHorizontallyScrolling(false);
        t.setAutoSizeTextTypeUniformWithConfiguration(11,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setContentDescription(description);return t;
    }
    String sKm(double km){return java.text.NumberFormat.getIntegerInstance(new Locale("nl","NL")).format(Math.round(km));}
    String value(double n){return Trip.finite(n)?sKm(n):"—";}
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    List<Trip> monthTrips(){List<Trip> out=new ArrayList<>();for(Trip t:Store.all(this))if(t.month().equals(month))out.add(t);return out;}
    String sig(List<Trip> trips,Trip a){
        StringBuilder b=new StringBuilder(month).append("|").append(Store.enabled(this)).append("|").append(DriveService.running).append("|").append(Store.name(this)).append("|").append(Store.vehicleLabel(this)).append("|").append(Store.odo(this))
            .append("|").append(a==null?"none":a.id).append("|").append(ExportManager.status(this,month)).append("|").append(ExportManager.uri(this,month)).append("|").append(DriveCloud.setupStatus(this)).append("|").append(DriveCloud.folder(this)).append("|").append(FolderSync.uri(this)).append("|").append(Store.prefs(this).getString("error","")).append("|").append(DriveService.backgroundAllowed(this)).append("|").append(Store.resumeId(this)).append("|").append(Store.held(this));
        for(Trip t:trips)b.append(Store.json(t).toString());return b.toString();
    }
    void updateUI(boolean force){
        try{
            Trip a=Store.active(this);List<Trip> trips=monthTrips();String sig=sig(trips,a);
            if(force||!sig.equals(signature)||liveTitle==null){signature=sig;render(trips,a);}else updateLive(a);
        }catch(RuntimeException|LinkageError e){CrashLog.record(this,"Hoofdscherm laden",e);toast("Gegevens lezen mislukt. Bekijk de foutdetails.");}
    }
    double currentOdo(Trip a){
        if(a!=null&&Trip.finite(a.fromOdo))return a.fromOdo+a.meters/1000.0;
        return Store.odo(this);
    }
    void updateOdo(Trip a){
        double n=currentOdo(a);
        odoValue.setText(Trip.finite(n)?sKm(n):"—");
        odoValue.setContentDescription(Trip.finite(n)?"Kilometerstand "+Math.round(n)+" kilometer, wijzigen":"Kilometerstand instellen");
        odoHint.setText("Nog niet ingesteld");
        odoHint.setVisibility(Trip.finite(n)?View.GONE:View.VISIBLE);
        odoEdit.setText(Trip.finite(n)?"Wijzigen":"Instellen");
        odoEdit.setContentDescription(Trip.finite(n)?"Kilometerstand wijzigen":"Kilometerstand instellen");
    }
    void adjustOdo(int step){
        double before=currentOdo(Store.active(this));
        if(!Trip.finite(before)){editOdo();return;}
        saveOdo(Math.max(0,Trip.whole(before)+step));
    }
    boolean saveOdo(double n){
        try{
            DriveService.setCurrentOdo(this,n);
            updateUI(true);return true;
        }catch(IllegalArgumentException ex){toast(ex.getMessage());return false;}
        catch(Exception ex){toast("Kilometerstand opslaan mislukt. Probeer opnieuw.");return false;}
    }
    void editOdo(){
        Trip a=Store.active(this);
        RitlogPopup popup=new RitlogPopup("Kilometerstand aanpassen");
        LinearLayout l=popup.content;
        add(l,txt("Huidige dashboardstand (km)",13,MUTED,false));gap(l,8);
        EditText e=new EditText(this);
        e.setSingleLine(true);e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE|android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setText(input(currentOdo(a)));e.setHint("125000");
        e.setSelectAllOnFocus(true);e.setTextSize(34);e.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));
        e.setGravity(Gravity.CENTER);e.setTextColor(INK);e.setHintTextColor(MUTED);
        e.setHighlightColor(dark?0xff40566B:0xffCFDFEC);
        e.setPadding(dp(12),dp(12),dp(12),dp(12));e.setMinHeight(dp(74));
        e.setBackground(depth(palette.instrumentTop,palette.instrumentBottom,12));
        e.setContentDescription("Kilometerstand in hele kilometers");
        if(Build.VERSION.SDK_INT>=29){
            GradientDrawable cursor=shape(TEAL,1);cursor.setSize(dp(2),dp(32));e.setTextCursorDrawable(cursor);
        }
        add(l,e);gap(l,10);
        add(l,txt(a==null?"Afgeronde ritten blijven ongewijzigd.":"Afgeronde ritten blijven ongewijzigd. De beginstand van de lopende rit wordt opnieuw berekend.",12,MUTED,false));
        Runnable save=()->{
            try{double n=parse(e);if(!Trip.validOdo(n))throw new NumberFormatException();
                if(saveOdo(n)){popup.close();toast("Kilometerstand opgeslagen");}
            }catch(Exception ex){toast("Voer een geldige hele kilometerstand in.");}
        };
        popup.actions("Annuleren","Opslaan",save);
        popup.show(e);
    }
    void updateLive(Trip a){
        updateOdo(a);
        boolean on=Store.enabled(this)&&DriveService.locationAllowed(this)&&DriveService.btAllowed(this);
        boolean connected=Store.prefs(this).getBoolean("connected",false)&&DriveService.running;
        liveTitle.setText(a!=null?"Rit wordt geregistreerd":on&&Store.held(this)?"Wacht op volgende verbinding":"Automatische registratie");
        liveSub.setText(a!=null?(a.manual?"Handmatige rit":connected?"Bluetooth verbonden · GPS actief":"Rit herstellen")+"\nGestart om "+Trip.format(a.start,"HH:mm"):on?"Wacht op "+Store.name(this):Store.name(this));
        if(a!=null&&a.id.equals(Store.resumeId(this)))liveSub.append("\nHervat bij volgend vertrek");
        liveKm.setText(a!=null?sKm(a.wholeKm())+" km":on?"Aan":"Uit");
        liveKm.setTextColor(a!=null?TEAL:palette.heroBadgeText);
    }
    void render(List<Trip> trips,Trip a){
        int pos=scroll==null?0:scroll.getScrollY();root.removeAllViews();
        LinearLayout fixed=column();fixed.setPadding(dp(16),dp(10),dp(16),dp(8));add(root,fixed);
        LinearLayout header=row();LinearLayout title=column();add(title,txt("Ritlog",26,INK,true));TextView carLabel=txt(Store.vehicleLabel(this),13,MUTED,false);carLabel.setOnClickListener(v->settings());add(title,carLabel);weight(header,title);
        TextView settings=quietButton("Instellingen",this::settings);header.addView(settings,new LinearLayout.LayoutParams(-2,-2));add(fixed,header);gap(fixed,8);
        LinearLayout odoCard=card(fixed),odoRow=row();
        odoCard.setBackground(depth(palette.instrumentTop,palette.instrumentBottom,16));odoCard.setElevation(dp(2));
        odoCard.setPadding(dp(13),dp(10),dp(12),dp(10));
        LinearLayout readout=column();add(readout,txt("Kilometerstand (km)",13,MUTED,false));
        odoValue=txt("",44,INK,false);odoValue.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));odoValue.setIncludeFontPadding(false);
        odoValue.setSingleLine(true);odoValue.setHorizontallyScrolling(false);odoValue.setAutoSizeTextTypeUniformWithConfiguration(18,44,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        odoValue.setOnClickListener(v->editOdo());odoValue.setFocusable(true);readout.addView(odoValue,new LinearLayout.LayoutParams(-1,dp(60)));
        odoHint=txt("",12,MUTED,false);add(readout,odoHint);weight(odoRow,readout);horizontal(odoRow,6);
        LinearLayout odoControls=column(),steps=row();
        odoMinus=button("−",false,()->adjustOdo(-1));odoMinus.setTextSize(23);odoMinus.setPadding(0,0,0,0);odoMinus.setContentDescription("Kilometerstand min één");steps.addView(odoMinus,new LinearLayout.LayoutParams(dp(46),dp(46)));
        horizontal(steps,4);odoPlus=button("+",false,()->adjustOdo(1));odoPlus.setTextSize(23);odoPlus.setPadding(0,0,0,0);odoPlus.setContentDescription("Kilometerstand plus één");steps.addView(odoPlus,new LinearLayout.LayoutParams(dp(46),dp(46)));
        add(odoControls,steps);odoEdit=quietButton("Instellen",this::editOdo);add(odoControls,odoEdit);
        odoRow.addView(odoControls,new LinearLayout.LayoutParams(-2,-2));add(odoCard,odoRow);
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=column();body.setPadding(dp(16),dp(3),dp(16),dp(24));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        LinearLayout hero=column();hero.setBackground(border(palette.hero,12,LINE));hero.setPadding(dp(13),dp(13),dp(13),dp(13));add(body,hero);
        LinearLayout head=row();liveTitle=txt("",16,palette.heroTitle,true);weight(head,liveTitle);liveKm=txt("",14,palette.heroBadgeText,true);liveKm.setPadding(dp(9),dp(5),dp(9),dp(5));liveKm.setBackground(shape(palette.heroBadge,8));head.addView(liveKm);add(hero,head);
        gap(hero,7);liveSub=txt("",14,palette.heroText,false);add(hero,liveSub);updateLive(a);gap(hero,a==null?5:10);
        if(a!=null){
            boolean armed=a.id.equals(Store.resumeId(this));
            add(hero,button(armed?"Hervatten annuleren":"Rit hervatten bij volgend vertrek",!armed,()->{
                if(DriveService.setResume(this,a.id,!armed))updateUI(true);else toast("Hervatkeuze kon niet worden opgeslagen.");
            }));gap(hero,7);add(hero,button("Rit beëindigen",false,()->DriveService.launch(this,DriveService.END)));
        }
        else{
            LinearLayout actions=row();
            boolean enabled=Store.enabled(this);
            TextView toggle=compactAction(enabled?"Uitschakelen":"Inschakelen",enabled?"Bewaking uitschakelen":"Bewaking inschakelen",()->{
                if(Store.enabled(this)){Store.prefs(this).edit().putBoolean("enabled",false).commit();DriveService.launch(this,DriveService.OFF);updateUI(true);}
                else ensure("enable");
            });
            TextView manual=compactAction("Handmatige rit","Start handmatige rit",()->ensure("manual"));
            actions.addView(toggle,new LinearLayout.LayoutParams(0,dp(44),1));
            horizontal(actions,8);actions.addView(manual,new LinearLayout.LayoutParams(0,dp(44),1));add(hero,actions);
        }
        // Offer a deliberate continuation of the most recently completed trip.
        if(a==null){
            Trip previous=Store.latest(this);
            if(previous!=null){
                gap(body,10);LinearLayout resume=card(body);
                boolean armed=previous.id.equals(Store.resumeId(this));
                add(resume,txt(armed?"Volgende vertrek: vorige rit hervatten":"Vorige rit hervatten",16,INK,true));
                gap(resume,5);add(resume,txt(Trip.format(previous.start,"dd-MM HH:mm")+" · "+sKm(previous.wholeKm())+" km"+(armed?" · staat klaar":""),13,MUTED,false));
                gap(resume,8);add(resume,button(armed?"Hervatten annuleren":"Rit hervatten bij volgend vertrek",!armed,()->{
                    if(!DriveService.setResume(this,previous.id,!armed)){toast("Hervatkeuze kon niet worden opgeslagen.");return;}updateUI(true);
                    if(!armed)toast("Bij de volgende Bluetooth-verbinding gaat dezelfde rit verder.");
                }));
            }
        }
        String error=Store.prefs(this).getString("error","");
        if(!error.isEmpty()){gap(body,9);TextView warning=txt(error,13,ORANGE,false);add(body,warning);}
        if(Store.device(this).isEmpty()||!DriveService.locationAllowed(this)||!DriveService.btAllowed(this)){
            gap(body,10);LinearLayout setup=card(body);add(setup,txt("Koppel je auto",16,INK,true));add(setup,txt("Selecteer de bestaande Bluetooth-koppeling en geef nauwkeurige locatie toegang.",13,MUTED,false));gap(setup,10);add(setup,button("Bluetooth-apparaat kiezen",false,()->ensure("choose")));
        }else if(!DriveService.backgroundAllowed(this)&&Build.VERSION.SDK_INT>=29){
            gap(body,9);TextView warn=txt("Voor herstart op de achtergrond: geef locatie ‘Altijd toestaan’ in Instellingen.",13,ORANGE,false);warn.setOnClickListener(v->backgroundPermission());add(body,warn);
        }
        gap(body,19);
        LinearLayout monthRow=row();
        TextView prev=quietButton("‹",()->{month=YearMonth.parse(month).minusMonths(1).toString();updateUI(true);});prev.setTextSize(26);prev.setContentDescription("Vorige maand");monthRow.addView(prev,new LinearLayout.LayoutParams(dp(46),-2));TextView monthLabel=txt(XlsxWriter.monthLabel(month),20,INK,true);monthLabel.setGravity(Gravity.CENTER);weight(monthRow,monthLabel);
        TextView next=quietButton("›",()->{month=YearMonth.parse(month).plusMonths(1).toString();updateUI(true);});next.setTextSize(26);next.setContentDescription("Volgende maand");monthRow.addView(next,new LinearLayout.LayoutParams(dp(46),-2));add(body,monthRow);
        gap(body,10);LinearLayout metrics=card(body),nums=row();double total=0;int review=0;for(Trip t:trips){total+=t.wholeKm();if(t.needsReview())review++;}
        LinearLayout n1=column();add(n1,txt("Ritten",12,MUTED,false));add(n1,txt(Integer.toString(trips.size()),26,INK,true));weight(nums,n1);
        LinearLayout n2=column();add(n2,txt("Kilometers",12,MUTED,false));add(n2,txt(sKm(total),26,INK,true));weight(nums,n2);
        LinearLayout n3=column();add(n3,txt("Te controleren",12,MUTED,false));add(n3,txt(Integer.toString(review),26,review>0?ORANGE:INK,true));weight(nums,n3);add(metrics,nums);
        gap(body,5);
        // Keep the monthly file available without showing Google account sign-in.
        LinearLayout fileRow=row();LinearLayout fileInfo=column();
        add(fileInfo,txt("Maandbestand",14,INK,true));add(fileInfo,txt(ExportManager.filename(month),12,MUTED,false));weight(fileRow,fileInfo);
        fileRow.addView(quietButton("Excel  ›",this::exportOptions),new LinearLayout.LayoutParams(-2,-2));add(body,fileRow);
        line(body);gap(body,15);add(body,txt("Ritten",20,INK,true));gap(body,5);
        if(trips.isEmpty()){add(body,txt("Nog geen ritten deze maand",14,MUTED,false));}
        else {
            Collections.reverse(trips);String day="";
            for(Trip t:trips){
                String date=Trip.format(t.start,"yyyy-MM-dd");
                if(!date.equals(day)){
                    gap(body,day.isEmpty()?3:12);
                    String label=Trip.format(t.start,"EEEE d MMMM");
                    add(body,txt(label.substring(0,1).toUpperCase(new Locale("nl","NL"))+label.substring(1),14,MUTED,true));
                    gap(body,7);day=date;
                }
                tripCard(t);gap(body,10);
            }
        }
        scroll.post(()->scroll.scrollTo(0,pos));
    }
    /** A floating, scrollable Ritlog panel with a fixed footer, usable on both Fold displays. */
    final class RitlogPopup {
        final Dialog dialog;
        final LinearLayout panel,content,footer;
        RitlogPopup(String title){
            dialog=new Dialog(MainActivity.this);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            panel=column();panel.setBackground(border(SURFACE,18,LINE));
            panel.setClipToOutline(true);
            panel.setFocusableInTouchMode(true);
            LinearLayout heading=column();heading.setPadding(dp(18),dp(15),dp(18),dp(11));
            add(heading,txt(title,22,INK,true));add(panel,heading);line(panel);
            ScrollView sv=new ScrollView(MainActivity.this);sv.setFillViewport(false);sv.setClipToPadding(false);
            content=column();content.setPadding(dp(16),dp(12),dp(16),dp(12));
            sv.addView(content,new ScrollView.LayoutParams(-1,-2));
            panel.addView(sv,new LinearLayout.LayoutParams(-1,-2,1));
            line(panel);footer=row();footer.setPadding(dp(12),dp(9),dp(12),dp(9));add(panel,footer);
            dialog.setContentView(panel);
            Window w=dialog.getWindow();
            if(w!=null){
                w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);w.setDimAmount(.55f);w.setGravity(Gravity.CENTER);
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            }
            dialog.setCanceledOnTouchOutside(true);
        }
        void close(){dialog.dismiss();}
        void actions(String dismissLabel,String positiveLabel,Runnable positive){
            if(positiveLabel==null){
                weight(footer,button(dismissLabel,false,this::close));
            }else{
                weight(footer,button(dismissLabel,false,this::close));horizontal(footer,8);
                weight(footer,button(positiveLabel,true,positive));
            }
        }
        void show(){show(null);}
        void show(EditText initialFocus){
            // Measure natural height against the current content bounds, not the
            // unfolded display size; weighted scroll body reserves the header/footer.
            int availableW=root.getWidth()-root.getPaddingLeft()-root.getPaddingRight();
            int availableH=root.getHeight()-root.getPaddingTop()-root.getPaddingBottom();
            if(availableW<=0)availableW=getResources().getDisplayMetrics().widthPixels;
            if(availableH<=0)availableH=getResources().getDisplayMetrics().heightPixels;
            int width=Math.max(dp(1),Math.min(dp(480),availableW-dp(30)));
            int maxHeight=Math.max(dp(1),Math.min(dp(760),availableH-dp(28)));
            panel.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxHeight,View.MeasureSpec.AT_MOST));
            int height=Math.min(maxHeight,panel.getMeasuredHeight());
            if(initialFocus!=null){
                initialFocus.requestFocus();
                Window w=dialog.getWindow();if(w!=null)w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
            dialog.show();
            Window w=dialog.getWindow();if(w!=null)w.setLayout(width,height);
            if(initialFocus==null)panel.requestFocus();else{
                initialFocus.requestFocus();initialFocus.selectAll();
                initialFocus.post(()->{
                    if(!dialog.isShowing()||!initialFocus.isAttachedToWindow())return;
                    android.view.inputmethod.InputMethodManager ime=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
                    if(ime!=null)ime.showSoftInput(initialFocus,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                });
            }
        }
    }
    void popupConfirm(String title,String message,String positive,Runnable action){
        RitlogPopup popup=new RitlogPopup(title);
        add(popup.content,txt(message,14,INK,false));
        popup.actions("Annuleren",positive,()->{popup.close();action.run();});popup.show();
    }
    void settingRow(LinearLayout parent,String label,Runnable action){
        LinearLayout r=row();r.setMinimumHeight(dp(48));r.setPadding(dp(5),dp(7),dp(5),dp(7));
        r.setBackground(feedback(shape(Color.TRANSPARENT,8),8));weight(r,txt(label,14,INK,true));horizontal(r,8);r.addView(txt("›",24,MUTED,false));
        r.setClickable(true);r.setFocusable(true);r.setOnClickListener(v->{try{action.run();}catch(RuntimeException|LinkageError e){CrashLog.status(this,"Actie kon niet worden uitgevoerd.",e);toast("Actie mislukt. Bekijk foutdetails.");}});add(parent,r);
    }
    void section(LinearLayout parent,String label){
        gap(parent,13);line(parent);gap(parent,10);add(parent,txt(label,13,MUTED,true));gap(parent,4);
    }
    void exportOptions(){
        RitlogPopup popup=new RitlogPopup("Maandbestand");LinearLayout content=popup.content;
        LinearLayout info=column();info.setBackground(border(palette.field,12,LINE));info.setPadding(dp(12),dp(12),dp(12),dp(12));add(content,info);
        add(info,txt(ExportManager.filename(month),16,INK,true));
        boolean cloud=DriveCloud.linked(this),folder=FolderSync.linked(this);
        if(cloud){gap(info,3);add(info,txt(DriveCloud.folderName(this)+" · "+DriveCloud.account(this),12,MUTED,false));}
        else if(folder){gap(info,3);add(info,txt(FolderSync.title(this)+" · map gekoppeld",12,MUTED,false));}
        String status=ExportManager.status(this,month);
        gap(info,5);add(info,txt(status,13,status.contains("mislukt")?ORANGE:MUTED,false));gap(content,12);
        add(content,button("Bestand opslaan",true,()->{popup.close();createExport();}));
        if(cloud||folder||!ExportManager.uri(this,month).isEmpty()){
            gap(content,7);add(content,button("Nu synchroniseren",false,()->{popup.close();ExportManager.refresh(this,month);FolderBackup.request(this);toast("Excel en back-up worden bijgewerkt");}));
        }
        if(cloud){
            gap(content,7);settingRow(content,"Open Drive-map",()->{popup.close();startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://drive.google.com/drive/folders/"+DriveCloud.folder(this))));});
            line(content);settingRow(content,"Drive ontkoppelen",()->popupConfirm("Drive ontkoppelen?","Stop automatische Drive-sync? Lokale ritten en bestaande bestanden blijven behouden.","Ontkoppelen",()->{DriveCloud.disconnect(this);popup.close();updateUI(true);}));
        }else if(folder){
            gap(content,7);settingRow(content,"Map ontkoppelen",()->{FolderSync.unlink(this);popup.close();updateUI(true);});
        }else{
            gap(content,7);settingRow(content,"Automatische map via Android",()->{popup.close();FolderSync.choose(this);});
        }
        popup.actions("Sluiten",null,null);popup.show();
    }
    // A compact route spine uses matching markers at each actual endpoint.
    void routePoint(LinearLayout parent,String address,boolean arrival){
        LinearLayout r=row();r.setGravity(Gravity.TOP);
        View marker=new View(this);marker.setBackground(arrival?shape(TEAL,7):border(Color.TRANSPARENT,7,MUTED));
        LinearLayout.LayoutParams markerParams=new LinearLayout.LayoutParams(dp(9),dp(9));
        markerParams.topMargin=dp(7);markerParams.leftMargin=dp(1);markerParams.rightMargin=dp(10);r.addView(marker,markerParams);
        TextView label=txt(address,15,arrival?INK:MUTED,arrival);label.setIncludeFontPadding(false);label.setLineSpacing(dp(2),1);
        weight(r,label);add(parent,r);
    }
    List<String> visibleIssues(Trip t){
        // Keep the stored estimate flag and review behaviour, but don't repeat the
        // routine GPS-estimation explanation in the UI.
        List<String> issues=new ArrayList<>(t.qualityIssues());issues.remove("Tellerstanden zijn GPS-schattingen");return issues;
    }
    void tripCard(Trip t){
        LinearLayout c=card(body);c.setBackground(feedback(border(SURFACE,14,LINE),14));c.setPadding(dp(14),dp(12),dp(14),dp(12));c.setElevation(dp(1));
        LinearLayout header=row();
        TextView time=txt(Trip.format(t.start,"HH:mm")+" – "+Trip.format(t.end,"HH:mm"),13,MUTED,true);weight(header,time);
        TextView km=txt(sKm(t.wholeKm())+" km",25,INK,true);km.setGravity(Gravity.RIGHT);km.setSingleLine(true);header.addView(km);
        horizontal(header,8);TextView arrow=txt("›",24,MUTED,false);header.addView(arrow);add(c,header);
        gap(c,12);routePoint(c,t.origin(),false);gap(c,9);routePoint(c,t.destination(),true);
        if(t.needsReview()){
            gap(c,10);line(c);LinearLayout review=row();
            TextView status=txt("Controle nodig",12,ORANGE,true);weight(review,status);
            review.addView(quietButton("Bevestigen",()->confirmExistingTrip(t.id)),new LinearLayout.LayoutParams(-2,-2));add(c,review);
        }
        // Tap anywhere on the card to access the complete trip incl. odometer and quality details.
        c.setClickable(true);c.setFocusable(true);c.setOnClickListener(v->edit(t.id));
    }
    void ensure(String action){
        pendingAction=action;ArrayList<String> missing=new ArrayList<>();
        if(Build.VERSION.SDK_INT>=31&&!DriveService.btAllowed(this))missing.add(Manifest.permission.BLUETOOTH_CONNECT);
        if(!action.equals("choose")&&!DriveService.locationAllowed(this)){missing.add(Manifest.permission.ACCESS_FINE_LOCATION);missing.add(Manifest.permission.ACCESS_COARSE_LOCATION);}
        if(Build.VERSION.SDK_INT>=33&&!DriveService.has(this,Manifest.permission.POST_NOTIFICATIONS)&&!action.equals("choose"))missing.add(Manifest.permission.POST_NOTIFICATIONS);
        if(!missing.isEmpty()){requestPermissions(missing.toArray(new String[0]),PERMS);return;}
        perform(action);
    }
    @Override public void onRequestPermissionsResult(int req,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(req,permissions,grants);
        if(req==PERMS){String a=pendingAction;pendingAction="";if(!DriveService.btAllowed(this)||(!a.equals("choose")&&!DriveService.locationAllowed(this))){
            new AlertDialog.Builder(this).setTitle("Toegang nodig").setMessage("Ritlog heeft Bluetooth en nauwkeurige locatie nodig. Geef deze rechten in Android-instellingen.").setPositiveButton("Instellingen",(d,w)->appSettings()).setNegativeButton("Annuleren",null).show();return;}
            perform(a);
        }else if(req==BACKGROUND)updateUI(true);
    }
    void perform(String a){
        pendingAction="";
        if("choose".equals(a)){chooseCar();return;}
        if("enable".equals(a)){
            if(Store.device(this).isEmpty()){chooseCar();return;}
            Store.prefs(this).edit().putBoolean("enabled",true).commit();
            if(!DriveService.launch(this,DriveService.MONITOR)){Store.prefs(this).edit().putBoolean("enabled",false).commit();toast("Bewaking starten mislukt.");}
            else if(Build.VERSION.SDK_INT>=29&&!DriveService.backgroundAllowed(this)){
                new AlertDialog.Builder(this).setTitle("Ook na herstart automatisch").setMessage("Ritlog kan de GPS op de achtergrond gebruiken als je Locatie → Altijd toestaan kiest. Er wordt alleen tijdens een rit locatie geregistreerd.").setPositiveButton("Locatietoegang regelen",(d,w)->backgroundPermission()).setNegativeButton("Later",null).show();
            }
        }else if("manual".equals(a)){if(!DriveService.launch(this,DriveService.MANUAL))toast("GPS starten mislukt.");}
        updateUI(true);
    }
    void chooseCar(){
        if(Store.active(this)!=null){toast("Beëindig eerst je huidige rit.");return;}
        if(!DriveService.btAllowed(this)){ensure("choose");return;}
        BluetoothManager bm=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);BluetoothAdapter bt=bm==null?null:bm.getAdapter();
        if(bt==null){toast("Bluetooth is niet beschikbaar.");return;}
        try{
            if(!bt.isEnabled()){new AlertDialog.Builder(this).setMessage("Zet Bluetooth aan en koppel je auto eerst via de Android-instellingen.").setPositiveButton("Bluetooth-instellingen",(d,w)->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))).setNegativeButton("Annuleren",null).show();return;}
            List<BluetoothDevice> devices=new ArrayList<>(bt.getBondedDevices());devices.sort(Comparator.comparing(d->d.getName()==null?d.getAddress():d.getName(),String.CASE_INSENSITIVE_ORDER));
            if(devices.isEmpty()){new AlertDialog.Builder(this).setMessage("Geen gekoppelde Bluetooth-apparaten gevonden. Koppel je auto in Android.").setPositiveButton("Bluetooth-instellingen",(d,w)->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))).setNegativeButton("Annuleren",null).show();return;}
            String[] labels=new String[devices.size()];int selected=-1;for(int i=0;i<devices.size();i++){BluetoothDevice d=devices.get(i);labels[i]=(d.getName()==null?"Onbekend apparaat":d.getName())+"\n"+d.getAddress();if(d.getAddress().equals(Store.device(this)))selected=i;}
            new AlertDialog.Builder(this).setTitle("Kies Bluetooth van je auto").setSingleChoiceItems(labels,selected,(dialog,index)->{
                BluetoothDevice d=devices.get(index);Store.prefs(this).edit().putString("device",d.getAddress()).putString("deviceName",d.getName()==null?d.getAddress():d.getName()).commit();
                dialog.dismiss();if(Store.enabled(this))DriveService.launch(this,DriveService.REFRESH);updateUI(true);toast("Auto geselecteerd. Schakel bewaking in.");
            }).setNegativeButton("Annuleren",null).show();
        }catch(Exception e){toast("Kan Bluetooth-apparaten niet lezen: "+e.getMessage());}
    }
    void backgroundPermission(){
        if(Build.VERSION.SDK_INT<29)return;
        if(!DriveService.locationAllowed(this)){ensure("enable");return;}
        if(Build.VERSION.SDK_INT==29)requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},BACKGROUND);
        else appSettings();
    }
    void appSettings(){startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
    void createExport(){
        pendingMonth=month;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(ExportManager.MIME).addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_TITLE,ExportManager.filename(month));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{startActivityForResult(intent,CREATE);}catch(Exception e){toast("Geen bestandskiezer beschikbaar.");}
    }
    @Override protected void onActivityResult(int req,int result,Intent data){
        super.onActivityResult(req,result,data);if(req==FolderBackup.REQUEST){FolderBackup.handle(this,result,data);return;}if(req==FolderSync.REQUEST){FolderSync.handle(this,result,data);return;}if(req==DriveCloud.CONNECT_REQUEST){DriveCloud.handleResult(this,result,data);return;}if(req==CREATE&&result==RESULT_OK&&data!=null&&data.getData()!=null){
            Uri uri=data.getData();String m=pendingMonth.isEmpty()?month:pendingMonth;
            try{getContentResolver().takePersistableUriPermission(uri,data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));}
            catch(Exception e){toast("Bestandsprovider gaf geen blijvende toegang. Koppeling kan na herstart opnieuw nodig zijn.");}
            ExportManager.link(this,m,uri);toast("Maandbestand wordt bijgewerkt");updateUI(true);
        }
    }
    EditText field(LinearLayout parent,String label,String initial,int input){
        gap(parent,7);add(parent,txt(label,13,MUTED,true));EditText e=new EditText(this);e.setSingleLine(true);e.setTextSize(15);e.setInputType(input);e.setText(initial);e.setSelectAllOnFocus(false);
        e.setPadding(dp(9),dp(9),dp(9),dp(9));e.setTextColor(INK);e.setHintTextColor(MUTED);e.setBackground(border(palette.field,8,LINE));add(parent,e);return e;
    }
    int numType(){return InputType.TYPE_CLASS_NUMBER;}
    String input(double n){return Trip.finite(n)?Trip.number(n).replace('.',','):"";}
    double parse(EditText e){String s=e.getText().toString().trim();if(s.isEmpty())return Double.NaN;double n=Double.parseDouble(s.replace(',','.'));if(n<0||!Trip.finite(n))throw new NumberFormatException();return n;}
    double parsePreserve(EditText e,double raw){
        double n=parse(e);
        // Opening/editing unrelated fields must not discard the stored sub-km precision.
        return Trip.finite(raw)&&Double.compare(n,Trip.whole(raw))==0?raw:n;
    }
    String string(EditText e){return e.getText().toString().trim();}
    LinearLayout dialogBody(ScrollView sv){LinearLayout l=column();l.setPadding(dp(22),dp(8),dp(22),dp(12));sv.addView(l);return l;}
    void copyDiagnostics(){
        String log=CrashLog.last(this);
        if(log.isEmpty()){toast("Geen fouten vastgelegd.");return;}
        android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Ritlog foutdetails",log));
        toast("Foutdetails gekopieerd");
    }
    void settings(){
        RitlogPopup popup=new RitlogPopup("Instellingen");LinearLayout l=popup.content;
        Switch themeSwitch=new Switch(this);themeSwitch.setText("Donkere modus");themeSwitch.setTextSize(15);themeSwitch.setTextColor(INK);
        int[][] states=new int[][]{new int[]{android.R.attr.state_checked},new int[]{}};
        themeSwitch.setThumbTintList(new ColorStateList(states,new int[]{palette.primary,MUTED}));
        themeSwitch.setTrackTintList(new ColorStateList(states,new int[]{dark?0xff526575:0xffA2B0BD,LINE}));
        themeSwitch.setChecked(dark);themeSwitch.setMinHeight(dp(48));add(l,themeSwitch);
        section(l,"Voertuig");
        add(l,txt("Bluetooth-auto",12,MUTED,false));add(l,txt(Store.name(this),17,INK,true));
        settingRow(l,"Andere auto kiezen",()->ensure("choose"));
        EditText model=field(l,"Merk en type",Store.vehicle(this),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText plate=field(l,"Kenteken",Store.plate(this),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        EditText init=field(l,"Initialen chauffeur",Store.initials(this),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        gap(l,6);add(l,txt("Deze voertuiggegevens worden gebruikt in je maandelijkse Excel-bestanden.",12,MUTED,false));
        settingRow(l,"Kilometerstand wijzigen",this::editOdo);
        section(l,"Beheer");
        settingRow(l,"Locatierechten beheren",this::backgroundPermission);line(l);
        settingRow(l,"Batterij-instellingen",()->startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        gap(l,4);add(l,txt("Ritlog wacht zonder melding op de Bluetooth-verbinding. Schakel eventuele fabrikant-specifieke batterijbesparing uit.",12,MUTED,false));
        section(l,"Back-up");
        add(l,txt(FolderBackup.status(this),13,MUTED,false));
        if(FolderSync.linked(this)){
            settingRow(l,"Nu back-up maken",()->{FolderBackup.request(this);popup.close();toast("Back-up wordt bijgewerkt");});
        }else settingRow(l,"Back-upmap koppelen",()->{popup.close();FolderSync.choose(this);});
        line(l);settingRow(l,"Back-up herstellen",()->{popup.close();FolderBackup.choose(this);});
        gap(l,4);add(l,txt("Je ritten, tellerstand en voertuiggegevens worden in je privémap bewaard. Koppel op een nieuwe telefoon opnieuw je auto en map.",12,MUTED,false));
        section(l,"App-updates · "+UpdateCheckJob.installed(this));
        settingRow(l,"Controleren op updates",()->UpdateCheckJob.check(this,true));line(l);
        settingRow(l,"GitHub Releases openen",()->UpdateCheckJob.openReleases(this));
        section(l,"Diagnose");
        settingRow(l,"Laatste foutdetails kopiëren",this::copyDiagnostics);
        gap(l,3);add(l,txt("Ritten worden lokaal opgeslagen. Adresopzoeking gebruikt de Android-geocoder indien beschikbaar.",12,MUTED,false));
        themeSwitch.setOnCheckedChangeListener((view,checked)->{
            if(checked==dark)return;
            if(!string(model).equals(Store.vehicle(this))||!string(plate).equalsIgnoreCase(Store.plate(this))||!string(init).equals(Store.initials(this))){
                themeSwitch.setChecked(dark);toast("Sla eerst je voertuiggegevens op.");return;
            }
            if(!Store.prefs(this).edit().putBoolean("darkMode",checked).commit()){
                themeSwitch.setChecked(dark);toast("Weergave opslaan mislukt.");return;
            }
            FolderBackup.request(this);popup.close();recreate();
        });
        popup.actions("Annuleren","Opslaan",()->{
            try{String i=string(init),m=string(model),p=string(plate).toUpperCase(Locale.ROOT);
                if(i.isEmpty()||i.length()>10)throw new IllegalArgumentException("Gebruik 1–10 tekens voor initialen.");
                if(m.isEmpty()||m.length()>60||p.isEmpty()||p.length()>20)throw new IllegalArgumentException("Vul merk, type en kenteken in.");
                boolean vehicleChanged=!m.equals(Store.vehicle(this))||!p.equals(Store.plate(this));
                Runnable save=()->{
                    Store.prefs(this).edit().putString("initials",i).putString("vehicleModel",m).putString("vehiclePlate",p).commit();FolderBackup.request(this);
                    if(vehicleChanged||!Store.prefs(this).getBoolean("wholeKmExportV1",false)){
                        ExportManager.refreshAll(this,Trip.format(System.currentTimeMillis(),"yyyy-MM"));
                        Store.prefs(this).edit().putBoolean("wholeKmExportV1",true).commit();
                    }
                    popup.close();updateUI(true);
                };
                if(vehicleChanged&&Store.vehicleSet(this)&&!Store.all(this).isEmpty()){
                    popupConfirm("Voertuiggegevens wijzigen?","De nieuwe gegevens worden ook gebruikt in bestaande maandbestanden op deze telefoon. Kies alleen een nieuwe waarde als de ritten bij dit voertuig horen.","Wijzigen",save);
                }else save.run();
            }catch(Exception e){toast(e.getMessage()==null?"Ongeldige tellerstand.":e.getMessage());}
        });popup.show();
    }
    void confirmExistingTrip(String id){
        Trip t=Store.get(this,id);if(t==null){toast("Rit niet gevonden.");return;}
        List<String> issues=visibleIssues(t);String notes=!issues.isEmpty()?"\n\nAandachtspunten:\n• "+android.text.TextUtils.join("\n• ",issues):"";
        new AlertDialog.Builder(this).setTitle("Rit bevestigen")
            .setMessage(t.origin()+" → "+t.destination()+"\n"+sKm(t.wholeKm())+" km"+notes+"\n\nKlopt dit voor jou?")
            .setNegativeButton("Terug",null).setNeutralButton("Aanpassen",(d,w)->edit(id))
            .setPositiveButton("Bevestigen",(d,w)->{
                try{
                    if(!Store.markReviewed(this,id))throw new IllegalStateException("Rit niet meer gevonden.");
                    try{ExportManager.refresh(this,t.month());}catch(RuntimeException e){CrashLog.record(this,"Excel bijwerken",e);}
                    updateUI(true);toast("Rit gecontroleerd");
                }catch(RuntimeException e){CrashLog.record(this,"Rit bevestigen",e);toast("Rit bevestigen mislukt: "+e.getMessage());}
            }).show();
    }
    void edit(String id){
        Trip t=Store.get(this,id);if(t==null)return;
        // A full-screen editor avoids AlertDialog's horizontal action row, which can
        // clip long labels on the narrow Fold cover display.
        Dialog d=new Dialog(this,dark?android.R.style.Theme_Material_NoActionBar:android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout page=column();page.setBackgroundColor(BG);
        page.setOnApplyWindowInsetsListener((view,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                view.setPadding(a.left,a.top,a.right,a.bottom);
            }else view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout title=column();title.setPadding(dp(18),dp(10),dp(18),dp(8));add(title,txt("Rit aanpassen",23,INK,true));add(page,title);
        ScrollView sv=new ScrollView(this);sv.setFillViewport(true);sv.setClipToPadding(false);page.addView(sv,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout l=column();l.setPadding(dp(18),dp(5),dp(18),dp(16));sv.addView(l,new ScrollView.LayoutParams(-1,-2));
        add(l,txt(Trip.format(t.start,"dd-MM-yyyy HH:mm")+" – "+Trip.format(t.end,"HH:mm"),13,MUTED,false));
        add(l,txt("GPS gemeten: "+sKm(t.meters/1000)+" km",15,INK,true));
        List<String> issues=visibleIssues(t);
        if(!issues.isEmpty()){
            gap(l,6);add(l,txt((t.reviewed?"Gecontroleerd · aandachtspunten":"Controleer deze gegevens:")+"\n• "+android.text.TextUtils.join("\n• ",issues),13,MUTED,false));
        }
        gap(l,6);add(l,txt("Opslaan en bevestigen markeert de rit als gecontroleerd.",12,MUTED,false));
        EditText from=field(l,"Vertrek (straat)",t.fromStreet,InputType.TYPE_CLASS_TEXT);
        EditText fromCity=field(l,"Vertrek (plaats/stad)",t.fromCity,InputType.TYPE_CLASS_TEXT);
        EditText to=field(l,"Bestemming (straat)",t.toStreet,InputType.TYPE_CLASS_TEXT);
        EditText toCity=field(l,"Bestemming (plaats/stad)",t.toCity,InputType.TYPE_CLASS_TEXT);
        EditText begin=field(l,"Beginstand (km)",input(t.fromOdo),numType()),end=field(l,"Eindstand (km)",input(t.toOdo),numType());
        EditText dist=field(l,"Afstand (km, als tellerstanden ontbreken)",input(t.meters/1000.0),numType());
        EditText priv=field(l,"Omrij privé km (0 indien niet van toepassing)",input(t.privateKm),numType());
        gap(l,4);add(l,button("Geen privé-km (0)",false,()->priv.setText("0")));
        EditText initials=field(l,"Initialen",t.initials.isEmpty()?Store.initials(this):t.initials,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        CheckBox exact=new CheckBox(this);exact.setTextColor(INK);exact.setText("Tellerstanden zijn gecontroleerd");exact.setChecked(!t.estimated&&Trip.finite(t.fromOdo)&&Trip.finite(t.toOdo));add(l,exact);
        CheckBox warning=new CheckBox(this);warning.setTextColor(INK);warning.setText("GPS-gegevens mogelijk onvolledig");warning.setChecked(t.incomplete);add(l,warning);
        gap(l,5);add(l,button("Adressen opnieuw opzoeken",false,()->{ExportManager.resolve(this,t);toast("Adresopzoeking gestart. Sluit dit venster en open de rit opnieuw.");}));
        LinearLayout footer=column();footer.setBackgroundColor(SURFACE);footer.setPadding(dp(12),dp(6),dp(12),dp(8));line(page);
        TextView saveConfirm=editorAction("Opslaan en bevestigen",true);
        TextView saveOnly=editorAction("Alleen opslaan",false);
        TextView cancel=editorAction("Annuleren",false);
        TextView remove=editorAction("Verwijderen",false);
        LinearLayout saveRow=row(),otherRow=row();
        saveRow.addView(saveConfirm,new LinearLayout.LayoutParams(0,dp(48),1));horizontal(saveRow,6);saveRow.addView(saveOnly,new LinearLayout.LayoutParams(0,dp(48),1));
        otherRow.addView(cancel,new LinearLayout.LayoutParams(0,dp(48),1));horizontal(otherRow,6);otherRow.addView(remove,new LinearLayout.LayoutParams(0,dp(48),1));
        add(footer,saveRow);gap(footer,4);add(footer,otherRow);add(page,footer);
        d.setContentView(page);
        Window window=d.getWindow();
        if(window!=null)window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        d.setOnShowListener(x->{
            if(window!=null){window.setLayout(-1,-1);SystemBars.apply(window,BG,dark);}
            page.requestApplyInsets();
        });
        cancel.setOnClickListener(v->d.dismiss());
            java.util.function.Consumer<Boolean> save=confirm->{
                try{
                    // Read a fresh copy; failed validation or cancelled confirmation never overwrites the stored trip.
                    Trip edited=Store.get(this,id);
                    if(edited==null)throw new IllegalStateException("Rit is niet meer beschikbaar. Open hem opnieuw.");
                    double a=parsePreserve(begin,t.fromOdo),b=parsePreserve(end,t.toOdo),k=parsePreserve(dist,t.meters/1000.0),p=parsePreserve(priv,t.privateKm);
                    if(Trip.finite(a)&&Trip.finite(b)&&b<a)throw new IllegalArgumentException("Eindstand mag niet lager zijn dan beginstand.");
                    if(exact.isChecked()&&(!Trip.finite(a)||!Trip.finite(b)))throw new IllegalArgumentException("Voor bevestigde tellerstanden zijn beide standen nodig. Haal anders het vinkje weg.");
                    double distance=Trip.finite(a)&&Trip.finite(b)?b-a:Trip.finite(k)?k:t.meters/1000.0;
                    double wholeDistance=Trip.finite(a)&&Trip.finite(b)?Math.max(0,Trip.whole(b)-Trip.whole(a)):Trip.whole(distance);
                    if(Trip.finite(p)&&Trip.whole(p)>wholeDistance)throw new IllegalArgumentException("Privé-km mogen niet hoger zijn dan de afstand.");
                    if(string(initials).length()>10)throw new IllegalArgumentException("Gebruik maximaal 10 tekens voor initialen.");
                    edited.fromStreet=string(from);edited.fromCity=string(fromCity);edited.toStreet=string(to);edited.toCity=string(toCity);edited.fromOdo=a;edited.toOdo=b;edited.privateKm=p;edited.initials=string(initials);
                    edited.estimated=!exact.isChecked();edited.incomplete=warning.isChecked();
                    if((!Trip.finite(a)||!Trip.finite(b))&&Trip.finite(k))edited.meters=k*1000;
                    edited.reviewed=confirm;
                    Runnable persist=()->{
                        try{
                            if(!Store.edit(this,edited))throw new IllegalStateException("Rit kon niet worden teruggevonden. Open hem opnieuw.");
                            // A sync failure must not make a successful local save appear to fail.
                            try{ExportManager.refresh(this,edited.month());}catch(RuntimeException e){CrashLog.record(this,"Excel bijwerken",e);}
                            d.dismiss();updateUI(true);toast(confirm?"Rit opgeslagen en gecontroleerd":"Rit opgeslagen");
                        }catch(RuntimeException e){CrashLog.record(this,"Rit opslaan",e);toast("Rit opslaan mislukt: "+e.getMessage());}
                    };
                    List<String> remaining=visibleIssues(edited);
                    if(confirm&&!remaining.isEmpty()){
                        new AlertDialog.Builder(this).setTitle("Rit als gecontroleerd markeren?")
                            .setMessage("Aandachtspunten:\n• "+android.text.TextUtils.join("\n• ",remaining)+"\n\nBevestigen betekent dat je de rit hebt nagekeken. Er worden geen ontbrekende gegevens verzonnen.")
                            .setNegativeButton("Terug",null).setPositiveButton("Toch bevestigen",(dialog,which)->persist.run()).show();
                    }else persist.run();
                }catch(Exception e){toast(e.getMessage()==null?"Controleer je invoer.":e.getMessage());}
            };
        saveConfirm.setOnClickListener(v->save.accept(true));
        saveOnly.setOnClickListener(v->save.accept(false));
        remove.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Rit verwijderen?").setMessage("De registratie wordt ook uit het gekoppelde maandbestand verwijderd. Je huidige tellerstand wordt niet teruggezet.").setNegativeButton("Annuleren",null).setPositiveButton("Verwijderen",(del,w)->{Store.delete(this,t.id);ExportManager.refresh(this,t.month());d.dismiss();updateUI(true);}).show());
        d.show();
    }
    TextView editorAction(String label,boolean primary){
        TextView action=button(label,primary,()->{});
        action.setSingleLine(false);action.setMaxLines(2);action.setGravity(Gravity.CENTER);
        action.setPadding(dp(5),dp(3),dp(5),dp(3));action.setMinHeight(dp(48));
        action.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        return action;
    }
}
