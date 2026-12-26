package nl.ritlog.app;

import java.text.SimpleDateFormat;
import java.util.*;

public final class Trip {
    public String id=UUID.randomUUID().toString();
    public long start, end, lastFix;
    public double meters, startLat=Double.NaN, startLon=Double.NaN, endLat=Double.NaN, endLon=Double.NaN;
    public double fromOdo=Double.NaN, toOdo=Double.NaN, privateKm=Double.NaN;
    public String fromStreet="", fromCity="", toStreet="", toCity="", initials="";
    public boolean estimated=true, incomplete=false, manual=false, reviewed=false;
    public List<String> qualityIssues(){
        ArrayList<String> issues=new ArrayList<>();
        if(!finite(fromOdo)||!finite(toOdo))issues.add("Tellerstand ontbreekt");
        else if(estimated)issues.add("Tellerstanden zijn GPS-schattingen");
        if(incomplete)issues.add("GPS mogelijk onvolledig");
        if(fromStreet.trim().isEmpty()||fromCity.trim().isEmpty())issues.add("Vertrekadres onvolledig");
        if(toStreet.trim().isEmpty()||toCity.trim().isEmpty())issues.add("Aankomstadres onvolledig");
        if(!finite(privateKm))issues.add("Privé-km niet ingevuld");
        if(initials.trim().isEmpty())issues.add("Initialen niet ingevuld");
        return issues;
    }
    public boolean hasQualityIssues(){return !qualityIssues().isEmpty();}
    // A deliberate human review is distinct from the quality of the measured data.
    public boolean needsReview(){return !reviewed&&hasQualityIssues();}

    public double km(){return finite(fromOdo)&&finite(toOdo)?Math.max(0,toOdo-fromOdo):meters/1000.0;}
    // Display and Excel use whole endpoints so each row and cumulative odometer agree.
    public static double whole(double n){return finite(n)?Math.round(n):Double.NaN;}
    public double wholeKm(){return finite(fromOdo)&&finite(toOdo)?Math.max(0,whole(toOdo)-whole(fromOdo)):whole(meters/1000.0);}
    public static boolean validOdo(double n){return finite(n)&&n>=0&&n<=99999999&&n==whole(n);}
    // Anchor an in-progress trip to a dashboard reading without resetting the GPS distance.
    public void correctCurrentOdo(double n){
        if(!validOdo(n))throw new IllegalArgumentException("Voer een geldige hele kilometerstand in.");
        double distance=meters/1000.0;
        if(!finite(distance)||distance<0||n<distance)throw new IllegalArgumentException("Tellerstand is lager dan de al afgelegde afstand.");
        fromOdo=n-distance;toOdo=n;estimated=true;
    }
    public String month(){return format(start,"yyyy-MM");}
    public static boolean finite(double v){return !Double.isNaN(v)&&!Double.isInfinite(v);}
    public static String format(long millis,String pattern){return new SimpleDateFormat(pattern,new Locale("nl","NL")).format(new Date(millis));}
    public static double round(double n){return Math.round(n*10)/10.0;}
    public static String number(double n){return finite(n)?Long.toString(Math.round(n)):"";}
    public static String coord(double lat,double lon){return finite(lat)&&finite(lon)?String.format(Locale.US,"%.5f, %.5f",lat,lon):"Onbekend";}
    public String origin(){String a=(fromStreet+" "+fromCity).trim();return a.isEmpty()?coord(startLat,startLon):a;}
    public String destination(){String a=(toStreet+" "+toCity).trim();return a.isEmpty()?coord(endLat,endLon):a;}
}
