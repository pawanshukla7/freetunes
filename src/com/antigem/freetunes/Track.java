package com.antigem.freetunes;

import org.json.JSONException;
import org.json.JSONObject;

public class Track {
    public String title;
    public String artist;
    public String url;
    public String localPath; // non-null when downloaded

    public Track(String title, String artist, String url, String localPath) {
        this.title = title;
        this.artist = artist;
        this.url = url;
        this.localPath = localPath;
    }

    public String source() {
        return localPath != null ? localPath : url;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("title", title == null ? "" : title);
            o.put("artist", artist == null ? "" : artist);
            o.put("url", url == null ? "" : url);
            o.put("localPath", localPath == null ? "" : localPath);
        } catch (JSONException ignored) {
        }
        return o;
    }

    public static Track fromJson(JSONObject o) {
        String lp = o.optString("localPath", "");
        return new Track(o.optString("title", "Untitled"),
                o.optString("artist", ""),
                o.optString("url", ""),
                lp.isEmpty() ? null : lp);
    }
}
