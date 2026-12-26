package nl.ritlog.app;
public class ReleaseVersionSmoke {
    static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
    public static void main(String[] args){
        check(ReleaseVersion.parse("1.4.0").compareTo(ReleaseVersion.parse("1.3.99"))>0,"minor");
        check(ReleaseVersion.parse("1.10.0").compareTo(ReleaseVersion.parse("1.9.9"))>0,"numeric version compare");
        check(ReleaseVersion.parse("1.4.0").compareTo(ReleaseVersion.parse("1.4.0"))==0,"equal");
        check(ReleaseVersion.parse("1.4.0-test")==null,"reject invalid");
        check("1.10.2".equals(ReleaseVersion.newestApk("<a title=\"Ritlog-1.10.2.apk\">Ritlog-1.10.2.apk</a> Ritlog-1.8.9.apk Ritlog-99.0.0-source.zip Ritlog-8.0.0.apk.old").toString()),"only valid APK filenames");
        check(ReleaseVersion.newestApk("Other-5.0.0.apk Ritlog-1.10.0-source.zip")==null,"ignore source/unrelated");
        System.out.println("PASS: numerical release ordering; filter only exact Ritlog APK names.");
    }
}
