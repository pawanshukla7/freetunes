package com.antigem.freetunes;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements MusicService.UiListener {
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Handler main = new Handler(Looper.getMainLooper());

    private MusicService service;
    private boolean bound = false;
    private final ServiceConnection conn = new ServiceConnection() {
        public void onServiceConnected(ComponentName name, IBinder b) {
            service = ((MusicService.LocalBinder) b).getService();
            service.setListener(MainActivity.this);
            bound = true;
            onChanged(service.current(), service.isPlaying());
        }
        public void onServiceDisconnected(ComponentName name) {
            bound = false;
            service = null;
        }
    };

    private LinearLayout discoverView, urlView, offlineView;
    private LinearLayout resultsBox, offlineBox;
    private TextView searchStatus, urlStatus, nowTitle;
    private EditText searchInput, urlInput, titleInput;
    private Button playPauseBtn, artistModeBtn;
    private SeekBar seekBar;
    private boolean seeking = false;
    private boolean artistMode = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        }
        buildUi();
        bindService(new Intent(this, MusicService.class), conn, Context.BIND_AUTO_CREATE);
        refreshOffline();
        startPositionTicker();
    }

    @Override
    protected void onDestroy() {
        if (bound) unbindService(conn);
        pool.shutdownNow();
        super.onDestroy();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setAllCaps(false);
        return b;
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.rgb(30, 30, 30));
        return t;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(248, 249, 250));

        // Tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(Color.rgb(18, 18, 18));
        final Button tDiscover = button("Discover");
        final Button tUrl = button("Direct URL");
        final Button tOffline = button("Offline");
        for (Button b : new Button[]{tDiscover, tUrl, tOffline}) {
            b.setTextColor(Color.WHITE);
            b.setBackgroundColor(Color.TRANSPARENT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1);
            tabs.addView(b, lp);
        }
        root.addView(tabs, new LinearLayout.LayoutParams(-1, -2));

        discoverView = new LinearLayout(this);
        discoverView.setOrientation(LinearLayout.VERTICAL);
        discoverView.setPadding(dp(14), dp(12), dp(14), dp(8));
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchInput = new EditText(this);
        searchInput.setHint("Search free music (artist, title, genre)");
        searchInput.setSingleLine(true);
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, -2, 1));
        artistModeBtn = button("Artist");
        artistModeBtn.setTextSize(12);
        artistModeBtn.setTextColor(Color.rgb(18, 18, 18));
        artistModeBtn.setBackgroundColor(Color.rgb(232, 245, 233));
        searchRow.addView(artistModeBtn);
        Button searchBtn = button("Search");
        searchRow.addView(searchBtn);
        discoverView.addView(searchRow);

        addCategoryRow(discoverView, "Bhajan & Devotional",
                new String[]{"Bhajan","Bhakti","Kirtan","Aarti","Shabad","Hanuman Chalisa","Satsang","Devotional"});
        addCategoryRow(discoverView, "Bhajan Artists",
                new String[]{"Anup Jalota","Jagjit Singh","M. S. Subbulakshmi","Pandit Jasraj","Hariharan","Suresh Wadkar","Lata Mangeshkar","Asha Bhosle"}, true);
        addCategoryRow(discoverView, "Languages",
                new String[]{"Hindi","Bhojpuri","Punjabi","Tamil","Telugu","Bengali","Marathi","Urdu","English","Nepali"});
        addCategoryRow(discoverView, "Moods & Occasions",
                new String[]{"Sad","Party","Happy","Romantic","Relax","Devotional","Dance","Motivation","Sleep","Patriotic"});
        addCategoryRow(discoverView, "Genres",
                new String[]{"Pop","Rock","Jazz","Classical","Hip Hop","Electronic","Lo-Fi","Ambient","Acoustic","Folk","Blues","Instrumental","Ghazal","Qawwali"});
        addCategoryRow(discoverView, "Artists",
                new String[]{"Lata Mangeshkar","Kishore Kumar","M. S. Subbulakshmi","Pawan Singh","Rabindranath Tagore"}, true);

        searchStatus = text("Pick a category or search public-domain and Creative Commons audio on Internet Archive.", 13);
        searchStatus.setPadding(0, dp(8), 0, dp(8));
        discoverView.addView(searchStatus);
        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll1 = new ScrollView(this);
        scroll1.addView(resultsBox);
        discoverView.addView(scroll1, new LinearLayout.LayoutParams(-1, 0, 1));

        urlView = new LinearLayout(this);
        urlView.setOrientation(LinearLayout.VERTICAL);
        urlView.setPadding(dp(14), dp(12), dp(14), dp(8));
        urlStatus = text("Paste a direct link to an MP3, OGG, M4A, WAV or Opus file.", 13);
        urlStatus.setPadding(0, 0, 0, dp(10));
        urlView.addView(urlStatus);
        urlInput = new EditText(this);
        urlInput.setHint("https://example.com/song.mp3");
        urlInput.setSingleLine(true);
        urlInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        urlView.addView(urlInput, new LinearLayout.LayoutParams(-1, -2));
        titleInput = new EditText(this);
        titleInput.setHint("Title (optional)");
        titleInput.setSingleLine(true);
        urlView.addView(titleInput, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout urlBtns = new LinearLayout(this);
        urlBtns.setOrientation(LinearLayout.HORIZONTAL);
        final Button playUrl = button("Play online");
        final Button saveUrl = button("Download");
        urlBtns.addView(playUrl, new LinearLayout.LayoutParams(0, -2, 1));
        urlBtns.addView(saveUrl, new LinearLayout.LayoutParams(0, -2, 1));
        urlView.addView(urlBtns);

        offlineView = new LinearLayout(this);
        offlineView.setOrientation(LinearLayout.VERTICAL);
        offlineView.setPadding(dp(14), dp(12), dp(14), dp(8));
        offlineBox = new LinearLayout(this);
        offlineBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll2 = new ScrollView(this);
        scroll2.addView(offlineBox);
        offlineView.addView(scroll2, new LinearLayout.LayoutParams(-1, -2));

        root.addView(discoverView, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(urlView, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(offlineView, new LinearLayout.LayoutParams(-1, 0, 1));
        discoverView.setVisibility(View.VISIBLE);
        urlView.setVisibility(View.GONE);
        offlineView.setVisibility(View.GONE);

        // Now playing bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(Color.rgb(18, 18, 18));
        bar.setPadding(dp(12), dp(8), dp(12), dp(10));
        nowTitle = text("Nothing playing", 15);
        nowTitle.setTextColor(Color.WHITE);
        nowTitle.setSingleLine(true);
        bar.addView(nowTitle);
        seekBar = new SeekBar(this);
        bar.addView(seekBar, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        Button prev = button("◀◀");
        playPauseBtn = button("▶ Play");
        Button next = button("▶▶");
        for (Button b : new Button[]{prev, playPauseBtn, next}) {
            b.setTextColor(Color.WHITE);
            b.setBackgroundColor(Color.rgb(29, 185, 84));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(100), dp(44));
            lp.leftMargin = dp(8);
            lp.rightMargin = dp(8);
            controls.addView(b, lp);
        }
        bar.addView(controls);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);

        tDiscover.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showTab(0); }
        });
        tUrl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showTab(1); }
        });
        tOffline.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showTab(2); refreshOffline(); }
        });
        artistModeBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                artistMode = !artistMode;
                artistModeBtn.setBackgroundColor(artistMode ? Color.rgb(29, 185, 84) : Color.rgb(232, 245, 233));
                artistModeBtn.setTextColor(artistMode ? Color.WHITE : Color.rgb(18, 18, 18));
                searchInput.setHint(artistMode ? "Search by artist name" : "Search free music (artist, title, genre)");
            }
        });
        searchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { doSearch(null); }
        });
        playUrl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { handleUrl(false); }
        });
        saveUrl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { handleUrl(true); }
        });
        playPauseBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (bound && service != null && service.current() != null) {
                    service.toggle();
                } else {
                    Toast.makeText(MainActivity.this, "Pick a track first", Toast.LENGTH_SHORT).show();
                }
            }
        });
        prev.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (bound && service != null) service.prev(); }
        });
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (bound && service != null) service.next(); }
        });
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {}
            public void onStartTrackingTouch(SeekBar s) { seeking = true; }
            public void onStopTrackingTouch(SeekBar s) {
                seeking = false;
                if (bound && service != null) service.seekTo(s.getProgress());
            }
        });
    }

    private void addCategoryRow(LinearLayout parent, String label, String[] items) {
        addCategoryRow(parent, label, items, false);
    }

    private void addCategoryRow(LinearLayout parent, String label, String[] items, boolean artists) {
        TextView tv = text(label, 13);
        tv.setPadding(0, dp(8), 0, dp(4));
        parent.addView(tv);
        android.widget.HorizontalScrollView scroller = new android.widget.HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (final String item : items) {
            Button chip = button(item);
            chip.setTextSize(12);
            chip.setTextColor(Color.rgb(18, 18, 18));
            chip.setBackgroundColor(Color.rgb(232, 245, 233));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(38));
            lp.rightMargin = dp(8);
            final String query = artists
                    ? "mediatype:audio AND creator:(" + item.replace("\"", "") + ")"
                    : "mediatype:audio AND (title:(" + item.replace("\"", "") + ") OR creator:(" + item.replace("\"", "") + ") OR subject:(" + item.replace("\"", "") + "))";
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    artistMode = false;
                    artistModeBtn.setBackgroundColor(Color.rgb(232, 245, 233));
                    artistModeBtn.setTextColor(Color.rgb(18, 18, 18));
                    searchInput.setText(item);
                    doSearch(query);
                }
            });
            row.addView(chip, lp);
        }
        scroller.addView(row);
        parent.addView(scroller, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showTab(int which) {
        discoverView.setVisibility(which == 0 ? View.VISIBLE : View.GONE);
        urlView.setVisibility(which == 1 ? View.VISIBLE : View.GONE);
        offlineView.setVisibility(which == 2 ? View.VISIBLE : View.GONE);
    }

    private String queueJson(List<Track> list) {
        JSONArray arr = new JSONArray();
        for (Track t : list) arr.put(t.toJson());
        return arr.toString();
    }

    private void playTrack(Track t, List<Track> list) {
        int idx = list.indexOf(t);
        if (idx < 0) idx = 0;
        Intent i = new Intent(this, MusicService.class);
        i.setAction(MusicService.ACTION_PLAY);
        i.putExtra("queue", queueJson(list));
        i.putExtra("index", idx);
        startForegroundService(i);
    }

    private void handleUrl(final boolean download) {
        final String u = urlInput.getText().toString().trim();
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            Toast.makeText(this, "Enter a http:// or https:// audio URL", Toast.LENGTH_SHORT).show();
            return;
        }
        String title = titleInput.getText().toString().trim();
        if (title.isEmpty()) {
            int slash = u.lastIndexOf('/');
            title = slash >= 0 && slash < u.length() - 1 ? u.substring(slash + 1) : "Online audio";
        }
        final Track t = new Track(title, "", u, null);
        if (!download) {
            playTrack(t, new ArrayList<Track>(java.util.Arrays.asList(t)));
            return;
        }
        pool.execute(new Runnable() {
            public void run() {
                try {
                    final Track saved = Downloader.download(MainActivity.this, t, null);
                    main.post(new Runnable() {
                        public void run() {
                            Toast.makeText(MainActivity.this, "Saved: " + saved.title, Toast.LENGTH_SHORT).show();
                            refreshOffline();
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        public void run() {
                            urlStatus.setText("Download failed: " + e.getMessage());
                            Toast.makeText(MainActivity.this, "Download failed", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
    }

    private String fetch(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "FreeTunes/1.0 (Android)");
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        c.disconnect();
        return sb.toString();
    }

    private void doSearch(String lucene) {
        final String raw = searchInput.getText().toString().trim();
        if (lucene == null && raw.isEmpty()) {
            Toast.makeText(this, "Type something to search", Toast.LENGTH_SHORT).show();
            return;
        }
        final String query = lucene != null ? lucene : (artistMode
                ? "mediatype:audio AND creator:(" + raw + ")"
                : "mediatype:audio AND (title:(" + raw + ") OR creator:(" + raw + ") OR subject:(" + raw + "))");
        final String label = raw.isEmpty() ? "category" : raw;
        resultsBox.removeAllViews();
        searchStatus.setText("Loading " + label + "...");
        pool.execute(new Runnable() {
            public void run() {
                final List<Track> found = new ArrayList<Track>();
                try {
                    String api = "https://archive.org/advancedsearch.php?q=" +
                            URLEncoder.encode(query, "UTF-8") +
                            "&fl[]=identifier&fl[]=title&fl[]=creator&rows=24&page=1&output=json";
                    JSONObject resp = new JSONObject(fetch(api));
                    JSONArray docs = resp.getJSONObject("response").getJSONArray("docs");
                    java.util.regex.Pattern spoken = java.util.regex.Pattern.compile(
                            "(?i)(bulletin|news|podcast|episode|" +
                            "(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\s+\\d{1,2},?\\s+\\d{4}|" +
                            "\\d{4}-\\d{2}-\\d{2})");
                    for (int i = 0; i < docs.length() && found.size() < 8; i++) {
                        JSONObject d = docs.getJSONObject(i);
                        String id = d.optString("identifier", "");
                        if (id.isEmpty()) continue;
                        String title = d.optString("title", id);
                        if (spoken.matcher(title).find()) continue;
                        Object creatorObj = d.opt("creator");
                        String creator = creatorObj instanceof JSONArray
                                ? ((JSONArray) creatorObj).optString(0, "")
                                : (creatorObj == null ? "" : String.valueOf(creatorObj));
                        try {
                            JSONObject meta = new JSONObject(fetch("https://archive.org/metadata/" + URLEncoder.encode(id, "UTF-8")));
                            JSONArray files = meta.optJSONArray("files");
                            String bestName = null;
                            int bestRank = 99;
                            for (int f = 0; f < files.length(); f++) {
                                JSONObject fo = files.getJSONObject(f);
                                String name = fo.optString("name", "");
                                String fmt = fo.optString("format", "").toLowerCase();
                                long size = fo.optLong("size", 0);
                                if (size <= 0 || size > 120L * 1024 * 1024) continue;
                                int rank = 99;
                                if (name.toLowerCase().endsWith(".mp3") || fmt.contains("mp3")) rank = fmt.contains("vbr") ? 0 : 1;
                                else if (name.toLowerCase().endsWith(".ogg") || name.toLowerCase().endsWith(".oga")) rank = 2;
                                else if (name.toLowerCase().endsWith(".m4a") || fmt.contains("m4a")) rank = 3;
                                if (rank < bestRank) { bestRank = rank; bestName = name; }
                            }
                            if (bestName != null) {
                                String url = "https://archive.org/download/" + id + "/" +
                                        URLEncoder.encode(bestName, "UTF-8").replace("+", "%20");
                                found.add(new Track(title, creator, url, null));
                            }
                        } catch (Exception ignored) {
                        }
                    }
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        public void run() { searchStatus.setText("Search failed: " + e.getMessage()); }
                    });
                    return;
                }
                main.post(new Runnable() {
                    public void run() {
                        searchStatus.setText(found.size() + " results — tap Play to stream or Download to save.");
                        for (Track t : found) addTrackRow(resultsBox, t, false, found);
                        if (found.size() == 0) {
                            searchStatus.setText("No playable audio found. Try another search or use Direct URL.");
                        }
                    }
                });
            }
        });
    }

    private void addTrackRow(LinearLayout parent, final Track t, final boolean offline, final List<Track> list) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundColor(Color.WHITE);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(8);

        String label = t.title;
        if (t.artist != null && t.artist.length() > 0) label += " — " + t.artist;
        TextView tv = text(label, 15);
        tv.setTextColor(Color.rgb(18, 18, 18));
        row.addView(tv);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button play = button("▶ Play");
        play.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { playTrack(t, list); }
        });
        btns.addView(play);
        if (offline) {
            Button del = button("✕ Delete");
            del.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    List<Track> lib = Downloader.loadLibrary(MainActivity.this);
                    for (Track x : lib) {
                        if (x.localPath != null && x.localPath.equals(t.localPath)) {
                            new File(x.localPath).delete();
                        }
                    }
                    lib.remove(t);
                    Downloader.saveLibrary(MainActivity.this, lib);
                    refreshOffline();
                    Toast.makeText(MainActivity.this, "Deleted", Toast.LENGTH_SHORT).show();
                }
            });
            btns.addView(del);
        } else {
            final Button save = button("↓ Download");
            save.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    save.setEnabled(false);
                    save.setText("Downloading...");
                    pool.execute(new Runnable() {
                        public void run() {
                            try {
                                Downloader.download(MainActivity.this, t, new Downloader.Progress() {
                                    public void onProgress(final int pct) {
                                        main.post(new Runnable() {
                                            public void run() { save.setText("Saving " + pct + "%"); }
                                        });
                                    }
                                });
                                main.post(new Runnable() {
                                    public void run() {
                                        save.setText("✓ Saved");
                                        refreshOffline();
                                    }
                                });
                            } catch (final Exception e) {
                                main.post(new Runnable() {
                                    public void run() {
                                        save.setEnabled(true);
                                        save.setText("↓ Retry");
                                        Toast.makeText(MainActivity.this, "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                    }
                                });
                            }
                        }
                    });
                }
            });
            btns.addView(save);
        }
        row.addView(btns);
        parent.addView(row, lp);
    }

    public void refreshOffline() {
        offlineBox.removeAllViews();
        List<Track> lib = Downloader.loadLibrary(this);
        TextView header = text(lib.size() + " downloaded track(s) — playable without internet", 14);
        header.setPadding(0, 0, 0, dp(10));
        offlineBox.addView(header);
        for (Track t : lib) addTrackRow(offlineBox, t, true, lib);
    }

    public void onChanged(Track t, boolean playing) {
        nowTitle.setText(t != null ? t.title : "Nothing playing");
        playPauseBtn.setText(playing ? "❚❚ Pause" : "▶ Play");
    }

    private void startPositionTicker() {
        main.postDelayed(new Runnable() {
            public void run() {
                if (bound && service != null && service.isPlaying() && !seeking) {
                    int d = service.duration();
                    if (d > 0) {
                        seekBar.setMax(d);
                        seekBar.setProgress(service.position());
                    }
                }
                startPositionTicker();
            }
        }, 500);
    }
}
