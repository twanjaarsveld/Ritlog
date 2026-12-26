package nl.ritlog.app;

public class GitHubReleaseSmoke {
    static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
    static String json(String tag, String name, boolean draft, boolean pre, long size) {
        return "{\"tag_name\":\""+tag+"\",\"draft\":"+draft+",\"prerelease\":"+pre+",\"assets\":[{\"name\":\""+name+"\",\"state\":\"uploaded\",\"size\":"+size+"}]}";
    }
    public static void main(String[] args) {
        check("2.0.0".equals(GitHubRelease.parse(json("v2.0.0","Ritlog-2.0.0.apk",false,false,10)).toString()),"stable v tag");
        check(GitHubRelease.parse(json("2.1.0","Ritlog-2.1.0.apk",false,false,10)).compareTo(ReleaseVersion.parse("2.0.0"))>0,"newer");
        check(GitHubRelease.parse(json("v2.1.0","Ritlog-2.1.0.apk",true,false,10))==null,"draft");
        check(GitHubRelease.parse(json("v2.1.0","Ritlog-2.1.0.apk",false,true,10))==null,"prerelease");
        check(GitHubRelease.parse(json("v2.1.0","Ritlog-2.0.0.apk",false,false,10))==null,"wrong APK");
        check(GitHubRelease.parse(json("v2.1.0","Ritlog-2.1.0.apk",false,false,0))==null,"empty APK");
        check(GitHubRelease.parse("{\"message\":\"Not found\"}")==null,"missing release");
        System.out.println("PASS: GitHub stable release, correct APK asset and version validation");
    }
}
