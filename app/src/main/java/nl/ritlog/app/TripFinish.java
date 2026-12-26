package nl.ritlog.app;

import android.content.Context;

final class TripFinish {
    static void finish(Context c,Trip t,long end,boolean incomplete){
        t.end=Math.max(t.start,end);
        t.incomplete|=incomplete||!Trip.finite(t.startLat)||t.lastFix==0||t.end-t.lastFix>90000;
        if(Trip.finite(t.fromOdo))t.toOdo=t.fromOdo+t.meters/1000.0;
        // Even a very short segment must be retained if the user requested continuation.
        boolean save=t.meters>=70||(t.end-t.start>=90000&&t.incomplete)||t.manual||t.id.equals(Store.resumeId(c));
        Store.finish(c,t,save);
        if(save){ExportManager.refresh(c,t.month());ExportManager.resolve(c,t);}
    }
}
