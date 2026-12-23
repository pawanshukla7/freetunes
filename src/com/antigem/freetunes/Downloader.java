package com.antigem.freetunes;

import android.content.Context;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class Downloader {
    public interface Progress {
        void onProgress(int percent);
    }

    public static File musicDir(Context ctx) {
        File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC);
        if (dir == null) dir = new File(ctx.getFilesDir(), "Music");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static File libraryFile(Context ctx) {
        return new File(musicDir(ctx), ".library.json");
    }

    public static List<Track> loadLibrary(Context ctx) {
        List<Track> out = new ArrayList<Track>();
        File f = libraryFile(ctx);
        if (!f.exists()) return out;
        try {
            String text = readAll(new FileInputStream(f));
            JSONArray arr = new JSONArray(text);
            for (int i = 0; i < arr.length(); i++) {
                Track t = Track.fromJson(arr.getJSONObject(i));
                if (t.localPath != null && new File(t.localPath).exists()) out.add(t);
            }
        } catch (Exception ignored) {
        }
        Collections.sort(out, new Comparator<Track>() {
            public int compare(Track a, Track b) {
                return new File(b.localPath).lastModified() > new File(a.localPath).lastModified() ? 1 : -1;
            }
        });
        return out;
    }

    public static void saveLibrary(Context ctx, List<Track> tracks) {
        try {
            JSONArray arr = new JSONArray();
            for (Track t : tracks) arr.put(t.toJson());
            FileOutputStream os = new FileOutputStream(libraryFile(ctx));
            os.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            os.close();
        } catch (Exception ignored) {
        }
    }

    private static String readAll(InputStream is) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) >= 0) bos.write(buf, 0, n);
        is.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String sanitize(String s) {
        if (s == null) return "track";
        String x = s.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").trim();
        if (x.length() > 70) x = x.substring(0, 70);
        if (x.length() == 0) x = "track";
        return x;
    }

    private static String extFromUrl(String url) {
        try {
            String path = new URL(url).getPath().toLowerCase();
            int q = path.lastIndexOf('.');
            if (q >= 0 && q > path.lastIndexOf('/')) {
                String ext = path.substring(q);
                if (ext.matches("\\.(mp3|ogg|oga|m4a|aac|wav|opus|flac)")) return ext;
            }
        } catch (Exception ignored) {
        }
        return ".mp3";
    }

    public static Track download(Context ctx, Track track, Progress progress) throws IOException {
        String ext = extFromUrl(track.url);
        String base = sanitize(track.title != null && !track.title.isEmpty() ? track.title : "track");
        File dir = musicDir(ctx);
        File target = new File(dir, base + ext);
        int i = 2;
        while (target.exists()) target = new File(dir, base + "-" + (i++) + ext);
        File part = new File(dir, target.getName() + ".part");

        String current = track.url;
        HttpURLConnection conn = null;
        try {
            for (int redirect = 0; redirect < 6; redirect++) {
                URL u = new URL(current);
                conn = (HttpURLConnection) u.openConnection();
                conn.setInstanceFollowRedirects("https".equals(u.getProtocol()));
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("User-Agent", "FreeTunes/1.0 (Android)");
                int code = conn.getResponseCode();
                if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308)
                        && conn.getHeaderField("Location") != null) {
                    String next = conn.getHeaderField("Location");
                    if (next.startsWith("/")) {
                        next = u.getProtocol() + "://" + u.getHost() + next;
                    }
                    current = next;
                    conn.disconnect();
                    continue;
                }
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                break;
            }
            if (conn == null) throw new IOException("No response");
            int total = conn.getContentLength();
            InputStream is = conn.getInputStream();
            OutputStream os = new FileOutputStream(part);
            byte[] buf = new byte[16384];
            long done = 0;
            int n;
            while ((n = is.read(buf)) >= 0) {
                os.write(buf, 0, n);
                done += n;
                if (progress != null && total > 0) {
                    progress.onProgress((int) (done * 100 / total));
                }
            }
            os.close();
            is.close();
            if (done < 1024) throw new IOException("File too small");
            if (!part.renameTo(target)) throw new IOException("Cannot save file");
        } catch (IOException e) {
            part.delete();
            throw e;
        } finally {
            if (conn != null) conn.disconnect();
        }

        Track saved = new Track(track.title, track.artist, track.url, target.getAbsolutePath());
        List<Track> lib = loadLibrary(ctx);
        lib.add(0, saved);
        saveLibrary(ctx, lib);
        return saved;
    }
}
