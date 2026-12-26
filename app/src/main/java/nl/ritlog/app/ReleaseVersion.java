package nl.ritlog.app;
import java.util.regex.*;
/** Only ordinary numbered Ritlog APK releases count; not source zips or unrelated files. */
final class ReleaseVersion implements Comparable<ReleaseVersion>{
    private static final Pattern NAME=Pattern.compile("^(\\d{1,4})\\.(\\d{1,4})\\.(\\d{1,4})$");
    private static final Pattern APK=Pattern.compile("(?<![A-Za-z0-9_-])Ritlog-(\\d{1,4}\\.\\d{1,4}\\.\\d{1,4})\\.apk(?![A-Za-z0-9._-])");
    final int major,minor,patch;
    private ReleaseVersion(Matcher m){major=Integer.parseInt(m.group(1));minor=Integer.parseInt(m.group(2));patch=Integer.parseInt(m.group(3));}
    static ReleaseVersion parse(String s){if(s==null)return null;Matcher m=NAME.matcher(s);return m.matches()?new ReleaseVersion(m):null;}
    static ReleaseVersion max(ReleaseVersion a,ReleaseVersion b){return a==null?b:b==null?a:a.compareTo(b)>=0?a:b;}
    static ReleaseVersion newestApk(String html){
        ReleaseVersion newest=null;Matcher m=APK.matcher(html);
        while(m.find())newest=max(newest,parse(m.group(1)));
        return newest;
    }
    @Override public int compareTo(ReleaseVersion other){int d=Integer.compare(major,other.major);if(d!=0)return d;d=Integer.compare(minor,other.minor);return d!=0?d:Integer.compare(patch,other.patch);}
    @Override public String toString(){return major+"."+minor+"."+patch;}
}
