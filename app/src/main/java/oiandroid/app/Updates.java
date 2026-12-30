package oiandroid.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Asks GitHub for the newest build of this app. */
final class Updates {
    final int build;
    final String name, download;                   // download: null if it has no APK

    private Updates(int build, String name, String download) { this.build = build; this.name = name; this.download = download; }

    static Updates check(String repository) throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + repository + "/releases/latest").openConnection();
        try {
            c.setConnectTimeout(10_000);
            c.setReadTimeout(15_000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "openisle-android");
            if (c.getResponseCode() != 200) throw new IOException("GitHub answered " + c.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) {
                    out.write(b, 0, n);
                    if (out.size() > 4 << 20) throw new IOException("Too long an answer");
                }
            }
            return parse(repository, out.toString("UTF-8"));
        } finally { c.disconnect(); }
    }

    static Updates parse(String repository, String json) throws JSONException {
        JSONObject r = new JSONObject(json);
        String tag = r.getString("tag_name"), download = null;
        JSONArray assets = r.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            String url = assets.getJSONObject(i).getString("browser_download_url");
            if (url.startsWith("https://github.com/" + repository + "/releases/download/") && url.endsWith(".apk")) download = url;
        }
        return new Updates(tag.matches("build-\\d{1,9}") ? Integer.parseInt(tag.substring(6)) : 0, r.optString("name", tag), download);
    }
}
