package nl.ritlog.app;

import org.json.JSONArray;
import org.json.JSONObject;

/** Accept only published, stable, numbered releases that have the matching named APK. */
final class GitHubRelease {
    static ReleaseVersion parse(String body) {
        try {
            JSONObject release=new JSONObject(body);
            if(release.optBoolean("draft",true)||release.optBoolean("prerelease",true))return null;
            String tag=release.optString("tag_name");
            ReleaseVersion version=ReleaseVersion.parse(tag.startsWith("v")?tag.substring(1):tag);
            if(version==null)return null;
            JSONArray assets=release.optJSONArray("assets");
            if(assets==null)return null;
            String expected="Ritlog-"+version+".apk";
            for(int i=0;i<assets.length();i++){
                JSONObject asset=assets.optJSONObject(i);
                if(asset!=null&&expected.equals(asset.optString("name"))&&"uploaded".equals(asset.optString("state"))&&asset.optLong("size",0)>0)return version;
            }
        } catch(Exception ignored) {}
        return null;
    }
}
