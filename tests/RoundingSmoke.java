package nl.ritlog.app;
import java.io.*;
import java.util.*;
import java.time.*;
public class RoundingSmoke {
  static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
  public static void main(String[] args)throws Exception{
    TimeZone.setDefault(TimeZone.getTimeZone("Europe/Amsterdam"));
    long start=LocalDateTime.of(2026,12,16,8,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    double odo=10000.0;List<Trip> trips=new ArrayList<>();double total=0;
    for(int i=0;i<10;i++){
      Trip t=new Trip();t.start=start+i*3600000;t.end=t.start+600000;t.fromOdo=odo;t.meters=240;
      odo+=t.meters/1000;t.toOdo=odo;t.privateKm=0;t.initials="AB";
      total+=t.wholeKm();trips.add(t);
    }
    check(Math.abs(odo-10002.4)<0.00001,"Raw odometer retains all short journeys");
    check(total==2,"Rounded endpoint differences telescope");
    Trip fallback=new Trip();fallback.start=start+12*3600000;fallback.end=fallback.start+10000;fallback.meters=12600;fallback.privateKm=3.6;
    check(fallback.wholeKm()==13,"GPS-only distance rounds to 13");
    trips.add(fallback);
    check(Trip.whole(15.4)==15&&Trip.whole(15.5)==16&&Double.isNaN(Trip.whole(Double.NaN)),"Round and preserve unknown");
    try(InputStream in=new FileInputStream(args[0]);OutputStream out=new FileOutputStream(args[1])){
      XlsxWriter.write(in,out,"2026-12",trips,"Test Auto","TEST-123");
    }
    System.out.println("Rounding, cumulative fractional distance, missing odometer, custom vehicle: PASS");
  }
}
