package nl.ritlog.app;
import java.io.*;
import java.time.*;
import java.util.*;
public class ExportSmoke {
    public static void main(String[] args)throws Exception{
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Amsterdam"));
        long start=LocalDateTime.of(2026,12,16,8,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        List<Trip> trips=new ArrayList<>();
        for(int i=0;i<93;i++){
            Trip t=new Trip();t.start=start+i*3600000L;t.end=t.start+1800000;t.meters=12340;t.fromStreet="Teststraat & laan <"+i+">";t.fromCity="Exampleville";t.toStreet="Testweg "+i;t.toCity="Sampletown";t.initials="AB";t.privateKm=0;
            if(i%2==0){t.fromOdo=50000+i*12.3;t.toOdo=t.fromOdo+12.3;t.estimated=false;}
            trips.add(t);
        }
        Trip other=new Trip();other.start=start-30L*86400000L;other.meters=4000;trips.add(other);
        try(FileInputStream in=new FileInputStream(args[0]);FileOutputStream out=new FileOutputStream(args[1])){XlsxWriter.write(in,out,"2026-12",trips);}
        try(FileInputStream in=new FileInputStream(args[0]);FileOutputStream out=new FileOutputStream(args[2])){XlsxWriter.write(in,out,"2026-12",Collections.emptyList());}
    }
}
