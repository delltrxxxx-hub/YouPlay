package com.youplay.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import org.json.JSONObject;

import java.io.InputStream;
import java.net.URL;

/** Keeps YouPlay playing in the background and shows the media notification / lock-screen controls. */
public class PlaybackService extends Service {
    static final String CH = "playback";
    static final int ID = 7;
    static String title = "", artist = "", art = "", lastArt = "";
    static boolean playing = false;
    static double pos = 0, dur = 0; static long posAt = 0;
    static Bitmap cover;
    MediaSession session;
    // while music plays the phone must not put the CPU or Wi-Fi to sleep, or the hidden player stutters and stops with the screen off
    PowerManager.WakeLock cpu; WifiManager.WifiLock wifi;
    // a pause between two tracks lasts a moment: let go of the locks and the foreground state only after a real pause
    final Handler h = new Handler(Looper.getMainLooper());
    final Runnable idle = () -> { if (!playing) { locks(false); stopForeground(STOP_FOREGROUND_DETACH); } };

    /** Called with the JSON the page sends: {title, artist, art, playing, src}. */
    static void update(Context c, String json) {
        try {
            JSONObject o = new JSONObject(json);
            title = o.optString("title"); artist = o.optString("artist"); art = o.optString("art"); playing = o.optBoolean("playing");
            dur = o.optDouble("dur", 0); if (o.has("pos")) { pos = o.optDouble("pos", 0); posAt = android.os.SystemClock.elapsedRealtime(); }
            Intent i = new Intent(c, PlaybackService.class).setAction("update");
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) {}
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CH, "Воспроизведение", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        session = new MediaSession(this, "YouPlay");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { MainActivity.media("play"); }
            @Override public void onPause() { MainActivity.media("pause"); }
            @Override public void onSkipToNext() { MainActivity.media("next"); }
            @Override public void onSkipToPrevious() { MainActivity.media("prev"); }
            @Override public void onStop() { MainActivity.media("pause"); }
            @Override public void onSeekTo(long ms) { pos = ms / 1000.0; posAt = android.os.SystemClock.elapsedRealtime(); MainActivity.mediaSeek(pos); }
        });
        session.setActive(true);
        try {
            cpu = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "YouPlay:playback");
            cpu.setReferenceCounted(false);
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            wifi = wm.createWifiLock(Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF, "YouPlay:playback");
            wifi.setReferenceCounted(false);
        } catch (Exception ignored) {}
    }
    void locks(boolean on) {
        try {
            if (on) { if (cpu != null && !cpu.isHeld()) cpu.acquire(6 * 60 * 60 * 1000L); if (wifi != null && !wifi.isHeld()) wifi.acquire(); }
            else { if (cpu != null && cpu.isHeld()) cpu.release(); if (wifi != null && wifi.isHeld()) wifi.release(); }
        } catch (Exception ignored) {}
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if ("toggle".equals(a) || "next".equals(a) || "prev".equals(a)) MainActivity.media(a);
        if (!art.isEmpty() && !art.equals(lastArt)) {
            final String url = art; lastArt = art;
            new Thread(() -> {
                try (InputStream in = new URL(url).openStream()) { cover = BitmapFactory.decodeStream(in); } catch (Exception e) { cover = null; }
                show();
            }).start();
        }
        show();
        return START_NOT_STICKY;
    }

    PendingIntent action(String a, int req) {
        return PendingIntent.getService(this, req, new Intent(this, PlaybackService.class).setAction(a), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    synchronized void show() {
        session.setMetadata(new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, dur > 0 ? (long) (dur * 1000) : -1)
            .build());
        session.setPlaybackState(new PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
            .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, (long) (pos * 1000), playing ? 1f : 0f, posAt > 0 ? posAt : android.os.SystemClock.elapsedRealtime())
            .build());
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFFFF5A36)
            .setContentTitle(title.isEmpty() ? "YouPlay" : title)
            .setContentText(artist)
            .setLargeIcon(cover)
            .setContentIntent(open)
            .setOngoing(playing)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_prev), "Назад", action("prev", 1)).build())
            .addAction(new Notification.Action.Builder(Icon.createWithResource(this, playing ? R.drawable.ic_pause : R.drawable.ic_play), playing ? "Пауза" : "Играть", action("toggle", 2)).build())
            .addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_next), "Далее", action("next", 3)).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(ID, n);
        h.removeCallbacks(idle);
        if (playing) locks(true);
        else h.postDelayed(idle, 15000);   // paused for 15 s: the notification stays but can be swiped away
    }

    @Override public IBinder onBind(Intent i) { return null; }
    @Override public void onDestroy() { h.removeCallbacks(idle); locks(false); session.release(); super.onDestroy(); }
}
