package com.antigem.freetunes;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.AudioAttributes;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

public class MusicService extends Service {
    public static final String ACTION_PLAY = "com.antigem.freetunes.PLAY";
    public static final String ACTION_TOGGLE = "com.antigem.freetunes.TOGGLE";
    public static final String ACTION_NEXT = "com.antigem.freetunes.NEXT";
    public static final String ACTION_STOP = "com.antigem.freetunes.STOP";
    private static final String CHANNEL_ID = "freetunes_playback";

    public interface UiListener {
        void onChanged(Track track, boolean playing);
    }

    public class LocalBinder extends Binder {
        MusicService getService() { return MusicService.this; }
    }

    private final IBinder binder = new LocalBinder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Track> queue = new ArrayList<Track>();
    private int index = -1;
    private MediaPlayer player;
    private MediaSession session;
    private UiListener listener;
    private boolean playing = false;

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                    getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
        session = new MediaSession(this, "FreeTunes");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            public void onPlay() { play(); }
            public void onPause() { pause(); }
            public void onSkipToNext() { next(); }
            public void onSkipToPrevious() { prev(); }
            public void onStop() { stopPlayback(); }
            public void onSeekTo(long pos) { seekTo((int) pos); }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForegroundCompat();
        if (intent != null) {
            String a = intent.getAction();
            if (ACTION_PLAY.equals(a)) {
                String json = intent.getStringExtra("queue");
                int start = intent.getIntExtra("index", 0);
                List<Track> incoming = new ArrayList<Track>();
                if (json != null) {
                    try {
                        JSONArray arr = new JSONArray(json);
                        for (int i = 0; i < arr.length(); i++) incoming.add(Track.fromJson(arr.getJSONObject(i)));
                    } catch (Exception ignored) {
                    }
                }
                if (incoming.size() > 0) playQueue(incoming, start);
            } else if (ACTION_TOGGLE.equals(a)) {
                toggle();
            } else if (ACTION_NEXT.equals(a)) {
                next();
            } else if (ACTION_STOP.equals(a)) {
                stopPlayback();
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        return START_STICKY;
    }

    private void startForegroundCompat() {
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(1, n);
        }
    }

    @Override
    public IBinder onBind(Intent intent) { return binder; }

    public void setListener(UiListener l) { listener = l; }

    public void setQueue(List<Track> q) {
        queue.clear();
        queue.addAll(q);
    }

    public Track current() {
        return (index >= 0 && index < queue.size()) ? queue.get(index) : null;
    }

    public List<Track> queue() { return queue; }

    public boolean isPlaying() { return playing; }

    public int position() { return player != null ? player.getCurrentPosition() : 0; }

    public int duration() { return player != null ? player.getDuration() : 0; }

    public void playQueue(List<Track> q, int start) {
        setQueue(q);
        playIndex(start);
    }

    public void toggle() {
        if (playing) pause(); else play();
    }

    public void play() {
        if (index < 0 && queue.size() > 0) playIndex(0);
        else if (player != null && !playing) {
            player.start();
            playing = true;
            updateState();
        }
    }

    public void pause() {
        if (player != null && playing) {
            player.pause();
            playing = false;
            updateState();
        }
    }

    public void seekTo(int ms) {
        if (player != null) {
            int d = player.getDuration();
            player.seekTo(Math.max(0, Math.min(ms, d > 0 ? d : ms)));
        }
    }

    public void next() {
        if (queue.size() == 0) return;
        playIndex((index + 1) % queue.size());
    }

    public void prev() {
        if (queue.size() == 0) return;
        playIndex((index - 1 + queue.size()) % queue.size());
    }

    public void stopPlayback() {
        releasePlayer();
        playing = false;
        session.setActive(false);
        stopForeground(true);
        notifyUi();
    }

    private void releasePlayer() {
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) {}
            player.release();
            player = null;
        }
    }

    private void playIndex(int i) {
        if (i < 0 || i >= queue.size()) return;
        releasePlayer();
        index = i;
        final Track t = queue.get(i);
        playing = false;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            player.setDataSource(t.source());
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    mp.start();
                    playing = true;
                    updateState();
                    startForegroundCompat();
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) { next(); }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    releasePlayer();
                    playing = false;
                    notifyUi();
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            releasePlayer();
        }
        updateState();
        startForegroundCompat();
    }

    private PendingIntent actionIntent(String action) {
        Intent i = new Intent(this, MusicService.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getService(this, action.hashCode(), i, flags);
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int pflags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) pflags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent content = PendingIntent.getActivity(this, 0, open, pflags);

        Track t = current();
        String title = t != null ? t.title : "FreeTunes";
        String artist = t != null ? t.artist : "";
        if (artist.length() > 0) title = title + " — " + artist;

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(R.drawable.ic_note)
                .setContentTitle(title)
                .setContentText(playing ? "Playing" : "Paused")
                .setContentIntent(content)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(R.drawable.ic_note, playing ? "Pause" : "Play", actionIntent(ACTION_TOGGLE))
                .addAction(R.drawable.ic_note, "Next", actionIntent(ACTION_NEXT))
                .addAction(R.drawable.ic_note, "Stop", actionIntent(ACTION_STOP));
        if (Build.VERSION.SDK_INT >= 21 && session != null) {
            b.setStyle(new Notification.MediaStyle()
                    .setMediaSession(session.getSessionToken())
                    .setShowActionsInCompactView(0, 1));
        }
        return b.build();
    }

    private void updateState() {
        Track t = current();
        if (session != null) {
            int state = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
            long pos = position();
            session.setPlaybackState(new PlaybackState.Builder()
                    .setState(state, pos, 1f)
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP)
                    .build());
            session.setActive(true);
            if (t != null) {
                MediaMetadata.Builder md = new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                        .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist == null ? "" : t.artist);
                session.setMetadata(md.build());
            }
        }
        startForegroundCompat();
        notifyUi();
    }

    private void notifyUi() {
        final Track t = current();
        final boolean p = playing;
        main.post(new Runnable() {
            public void run() {
                if (listener != null) listener.onChanged(t, p);
            }
        });
    }

    @Override
    public void onDestroy() {
        releasePlayer();
        if (session != null) session.release();
        super.onDestroy();
    }
}
