package nl.ritlog.app;

import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;

// Visual-only work must never prevent an Activity from loading.
final class SystemBars {
    static void apply(Window window,int background,boolean dark){
        try{
            window.setBackgroundDrawable(new ColorDrawable(background));
            window.setStatusBarColor(background);
            window.setNavigationBarColor(background);
            if(Build.VERSION.SDK_INT>=28)window.setNavigationBarDividerColor(background);
            if(Build.VERSION.SDK_INT>=29){window.setStatusBarContrastEnforced(false);window.setNavigationBarContrastEnforced(false);}
        }catch(RuntimeException ignored){}
        try{
            // Called AFTER setContentView. PhoneWindow.getInsetsController() may
            // dereference a missing DecorView on Android 17; don't call it at all.
            final View decor=window.getDecorView();
            if(decor==null)return;
            if(Build.VERSION.SDK_INT<30){legacy(decor,dark);return;}
            if(decor.isAttachedToWindow()){appearance(decor,dark);return;}
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                @Override public void onViewAttachedToWindow(View view){
                    view.removeOnAttachStateChangeListener(this);
                    view.post(()->appearance(view,dark));
                }
                @Override public void onViewDetachedFromWindow(View view){}
            });
        }catch(RuntimeException ignored){}
    }
    static void appearance(View decor,boolean dark){
        if(!decor.isAttachedToWindow())return;
        if(Build.VERSION.SDK_INT>=30){
            try{
                WindowInsetsController controller=decor.getWindowInsetsController();
                if(controller!=null){
                    int flags=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    controller.setSystemBarsAppearance(dark?0:flags,flags);
                    return;
                }
            }catch(RuntimeException ignored){}
        }
        try{legacy(decor,dark);}catch(RuntimeException ignored){}
    }
    private static void legacy(View decor,boolean dark){
        int mask=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int flags=decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(dark?(flags&~mask):(flags|mask));
    }
}
