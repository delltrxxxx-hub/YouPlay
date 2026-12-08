package com.youplay.app;

import android.content.ContentUris;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.provider.MediaStore;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One queue for YouTube Music (hidden page), SoundCloud (widget) and files (MediaPlayer). */
final class Player implements Engine.Listener {
    interface View { void onTrack(); void onState(); void onReady(JSONObject account); }

    final Context ctx; Engine engine; View view;
    List<Track> list = new ArrayList<>();
    int i = -1; String name = "";
    Track cur;
    boolean playing, shuffle, radio;
    int repeat = 0;   // 0 off, 1 all, 2 one
    double time, dur;
    MediaPlayer mp;
    long scTick = 0, lastPlay = 0, ytHush = 0;
    // watchdog: with the screen off the hidden page can miss the end of a track or get stuck buffering
    String endedFor = ""; double stallAt = -1; long stallSince = 0, stallFix = 0;
    // a new track was asked for but has not started yet: it still counts as playing, so the service keeps the phone awake
    // (otherwise, with the screen off, Android freezes the app between two tracks and the next one never loads)
    boolean loading; int kicks;
    final Runnable kick = new Runnable() { @Override public void run() {
        if (!loading || cur == null) return;
        kicks++;
        if (kicks > 5) { loading = false; playing = false; changed(); return; }   // ~40 s: give up, show it paused
        if ("yt".equals(cur.src)) { if (kicks == 2 || kicks == 4) engine.eng("play", null, "videoId", cur.videoId); else engine.control("play", "videoId", cur.videoId); }
        else if ("sc".equals(cur.src)) { if (kicks == 3) engine.scLoad(cur.url); else engine.scCmd("play"); }
        Ui.main.postDelayed(this, 7000);
    } };

    Player(Context c) { ctx = c; }

    void playList(List<Track> l, int at, String n) {
        if (l == null || l.isEmpty()) return;
        list = new ArrayList<>(); for (Track t : l) if (t.playable()) list.add(t.copy());
        if (list.isEmpty()) return;
        Track want = at >= 0 && at < l.size() ? l.get(at) : null;
        int k = 0; if (want != null) for (int j = 0; j < list.size(); j++) if (list.get(j).key().equals(want.key())) { k = j; break; }
        name = n == null ? "" : n; radio = false;
        if (shuffle) { Track first = list.remove(k); Collections.shuffle(list); list.add(0, first); k = 0; }
        playAt(k);
    }
    void addNext(Track t) { if (cur == null) { List<Track> l = new ArrayList<>(); l.add(t); playList(l, 0, "Очередь"); return; } list.add(i + 1, t.copy()); }
    void playAt(int k) {
        if (k < 0 || k >= list.size()) return;
        Track t = list.get(k);
        if (MainActivity.current != null && MainActivity.current.isDisliked(t)) { if (k + 1 < list.size()) playAt(k + 1); return; }
        stopAll(t.src);
        i = k; cur = t; time = 0; dur = t.duration; playing = true; lastPlay = System.currentTimeMillis();
        loading = !"local".equals(t.src); kicks = 0;
        Ui.main.removeCallbacks(kick); if (loading) Ui.main.postDelayed(kick, 7000);
        if ("yt".equals(t.src)) { engine.control("expectEnd", "value", true); engine.eng("play", null, "videoId", t.videoId); }
        else if ("sc".equals(t.src)) engine.scLoad(t.url);
        else playLocal(t);
        if (view != null) view.onTrack();
    }
    void stopAll(String except) {
        if (!"local".equals(except) && mp != null) { try { mp.stop(); } catch (Exception ignored) {} mp.release(); mp = null; }
        if (!"sc".equals(except) && cur != null && "sc".equals(cur.src)) engine.scCmd("pause");
        if (!"yt".equals(except) && cur != null && "yt".equals(cur.src)) engine.control("pause");
    }
    void playLocal(Track t) {
        try {
            if (mp != null) { mp.release(); mp = null; }
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            mp.setDataSource(ctx, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, Long.parseLong(t.id)));
            mp.setOnPreparedListener(p -> { if (MainActivity.current != null) MainActivity.current.onLocalPlayer(p); p.start(); playing = true; dur = p.getDuration() / 1000.0; changed(); });
            mp.setOnCompletionListener(p -> next(true));
            mp.setOnErrorListener((p, a, b) -> { Ui.main.postDelayed(() -> next(true), 400); return true; });
            mp.prepareAsync();
        } catch (Exception e) { Ui.main.postDelayed(() -> next(true), 400); }
    }
    void next(boolean auto) {
        if (repeat == 2 && auto) { seek(0); resume(); return; }
        if (i + 1 < list.size()) playAt(i + 1);
        else if (repeat == 1 && !list.isEmpty()) playAt(0);
        else if (cur != null && "yt".equals(cur.src)) { engine.control("expectEnd", "value", false); engine.control("next"); radio = true; }
        else pause();
    }
    void prev() { if (time > 3) seek(0); else if (i > 0) playAt(i - 1); else seek(0); }
    void toggle() { if (playing) pause(); else resume(); }
    void pause() {
        if (cur == null) return;
        loading = false;
        if ("yt".equals(cur.src)) engine.control("pause"); else if ("sc".equals(cur.src)) engine.scCmd("pause"); else if (mp != null) mp.pause();
        playing = false; changed();
    }
    void resume() {
        if (cur == null) return;
        if ("yt".equals(cur.src)) engine.control("play", "videoId", cur.videoId); else if ("sc".equals(cur.src)) engine.scCmd("play"); else if (mp != null) mp.start();
        playing = true; changed();
    }
    void seek(double t) {
        if (cur == null) return; time = t;
        if ("yt".equals(cur.src)) engine.control("seek", "time", t); else if ("sc".equals(cur.src)) engine.scCmd("seekTo", t * 1000); else if (mp != null) mp.seekTo((int) (t * 1000));
        changed();
    }
    void cmd(String op) { if ("toggle".equals(op)) toggle(); else if ("play".equals(op)) resume(); else if ("pause".equals(op)) pause(); else if ("next".equals(op)) next(false); else if ("prev".equals(op)) prev(); }
    void changed() { if (view != null) view.onState(); }

    /** Called 4× a second by the activity: keeps file/SoundCloud time moving. */
    void tick() {
        if (cur == null) return;
        if ("local".equals(cur.src) && mp != null) { try { time = mp.getCurrentPosition() / 1000.0; } catch (Exception ignored) {} }
        if ("sc".equals(cur.src) && playing) { long now = System.currentTimeMillis(); if (scTick > 0) time += (now - scTick) / 1000.0; scTick = now; } else scTick = 0;
    }

    // ── engine events ──
    @Override public void onState(JSONObject s) {
        String vid = s.optString("videoId");
        boolean sPlaying = s.optBoolean("playing"), reallyPlaying = sPlaying && s.optDouble("time", 0) > 0.5;
        if (cur == null) { if (radio && !vid.isEmpty() && reallyPlaying) adoptRadio(s); else return; }
        if (!"yt".equals(cur.src)) { if (sPlaying && System.currentTimeMillis() - ytHush > 1000) { ytHush = System.currentTimeMillis(); engine.control("pause"); } return; }
        if (!vid.isEmpty() && !vid.equals(cur.videoId)) {
            // Another video is reported. While our track is still loading this is the previous one (stopped at its end)
            // or a half-switched page: never follow it, or the screen shows one track while another plays.
            if (loading || !reallyPlaying) return;
            if (!radio && System.currentTimeMillis() - lastPlay < 6000) return;
            // YouTube Music really moved on by itself (autoplay / repeat): follow what plays
            int k = -1; for (int j = 0; j < list.size(); j++) if ("yt".equals(list.get(j).src) && vid.equals(list.get(j).videoId)) { k = j; break; }
            if (k >= 0) { i = k; cur = list.get(k); endedFor = ""; if (view != null) view.onTrack(); }
            else if (!radio && i + 1 < list.size()) { playAt(i + 1); return; }
            else if (!s.optString("title").isEmpty()) adoptRadio(s);
            else return;
        }
        playing = sPlaying;
        if (reallyPlaying) loading = false; else if (loading) playing = true;
        time = s.optDouble("time", 0); double d = s.optDouble("dur", 0); if (d > 0) dur = d;
        if (watchdog()) return;
        boolean filled = false;
        // the page reports title, artist and cover of exactly this video: fill what is missing, and fix a track
        // taken over from YouTube Music's own queue if it was named before the page caught up
        String st = s.optString("title", ""), sa = s.optString("artist", ""), art = s.optString("art", "");
        boolean fallbackArt = art.contains("i.ytimg.com/vi/");   // the video's own picture: used only when there is nothing better
        // a track whose saved name belongs to another video (saved by older versions when tracks got mixed up):
        // the page knows the real title of the video that plays, so the track takes it over
        if (!cur.adopted && reallyPlaying && !st.isEmpty() && !cur.title.isEmpty() && !sameTitle(st, cur.title)) { cur.adopted = true; cur.title = ""; cur.art = ""; }
        if (cur.adopted && !st.isEmpty() && !st.equals(cur.title)) { cur.title = st; cur.artist = sa; if (!art.isEmpty() && (!fallbackArt || cur.art.isEmpty())) cur.art = art; filled = true; }
        if (cur.adopted && !art.isEmpty() && !art.equals(cur.art) && (!fallbackArt || cur.art.isEmpty())) { cur.art = art; filled = true; }
        if (cur.art.isEmpty() && !art.isEmpty()) { cur.art = art; filled = true; }
        if (cur.album.isEmpty()) cur.album = s.optString("album", "");
        if (cur.title.isEmpty() && !st.isEmpty()) { cur.title = st; if (cur.artist.isEmpty()) cur.artist = sa; filled = true; }
        boolean likeChanged = cur.liked != s.optBoolean("liked") || cur.disliked != s.optBoolean("disliked");
        cur.liked = s.optBoolean("liked"); cur.disliked = s.optBoolean("disliked");
        if ((likeChanged || filled) && view != null) view.onTrack(); else changed();
    }
    /** True when it moved on to the next track itself. */
    boolean watchdog() {
        long now = System.currentTimeMillis();
        if (playing && time < 3) endedFor = "";   // started again (repeat one)
        // the track has reached its end and stopped, but the "ended" message never came
        if (!radio && !loading && !playing && dur > 5 && time >= dur - 1.2 && now - lastPlay > 5000 && !cur.videoId.equals(endedFor)) { endedFor = cur.videoId; next(true); return true; }
        // "playing" but the position has not moved for 10 s: ask the page to load from the same spot again
        if (playing && Math.abs(time - stallAt) < 0.05) { if (stallSince > 0 && now - stallSince > 10000 && now - stallFix > 15000) { stallFix = now; stallSince = now; engine.control("seek", "time", time); } }
        else { stallAt = time; stallSince = now; }
        return false;
    }
    /** The same song name, ignoring case, punctuation and extras like "(Official Video)". */
    static boolean sameTitle(String a, String b) {
        String x = (a == null ? "" : a).toLowerCase().replaceAll("[^\\p{L}\\p{N}]", ""), y = (b == null ? "" : b).toLowerCase().replaceAll("[^\\p{L}\\p{N}]", "");
        if (x.isEmpty() || y.isEmpty()) return true;
        return x.contains(y) || y.contains(x);
    }
    void adoptRadio(JSONObject s) {
        Track t = new Track(); t.src = "yt"; t.videoId = s.optString("videoId"); t.title = s.optString("title"); t.artist = s.optString("artist"); t.art = s.optString("art"); t.adopted = true;
        list.add(t); i = list.size() - 1; cur = t; endedFor = "";
        if (view != null) view.onTrack();
    }
    @Override public void onEnded(String videoId) { if (cur != null && "yt".equals(cur.src) && videoId.equals(cur.videoId) && !videoId.equals(endedFor)) { endedFor = videoId; next(true); } }
    @Override public void onReady(JSONObject account) { if (view != null) view.onReady(account); }
    @Override public void onSc(JSONObject ev) {
        if (cur == null || !"sc".equals(cur.src)) return;
        String e = ev.optString("ev");
        if ("play".equals(e)) { playing = true; loading = false; changed(); }
        else if ("pause".equals(e)) { if (!loading) { playing = false; changed(); } }
        else if ("progress".equals(e)) { loading = false; time = ev.optDouble("pos", time); scTick = System.currentTimeMillis(); if (!playing) { playing = true; changed(); } }
        else if ("sound".equals(e)) { double d = ev.optDouble("dur", 0); if (d > 0) dur = d; String a = ev.optString("art", ""); if (cur.art.isEmpty() && !a.isEmpty()) { cur.art = a.replace("-large.", "-t500x500."); if (view != null) view.onTrack(); } }
        else if ("finish".equals(e)) next(true);
        else if ("error".equals(e)) Ui.main.postDelayed(() -> next(true), 500);
    }
    static Uri unused() { return null; }
}
