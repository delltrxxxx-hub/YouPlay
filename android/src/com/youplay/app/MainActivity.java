package com.youplay.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.ContentUris;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** YouPlay for Android: a native interface (Android views) over hidden YouTube Music / SoundCloud helpers. */
public class MainActivity extends Activity implements Player.View {
    static MainActivity current;
    static final String REPO = "delltrxxxx-hub/YouPlay";

    SharedPreferences prefs;
    Engine engine; Player P;
    FrameLayout root, content, npBox, toastBox;
    LinearLayout appBox, tabs;
    final ArrayList<View> stack = new ArrayList<>();
    String tab = "home";
    final Map<String, View> tabRoots = new HashMap<>();
    JSONObject account = new JSONObject();
    boolean engineReady = false, online = true, scLogin = false, scChecked = false; String scUser = "";
    int insetTop, insetBottom, insetLeft, insetRight;
    LinearLayout mainCol, sideBox;
    int dom = 0xFF404040;   // the main colour of the cover that plays now

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        current = this;
        Ui.init(this);
        prefs = getSharedPreferences("youplay", MODE_PRIVATE);
        String th = prefs.getString("theme", "spotify");
        Ui.theme(th, prefs.getInt("accent." + th, 0));
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);

        root = new FrameLayout(this);
        setContentView(root);
        CookieManager.getInstance().setAcceptCookie(true);
        P = new Player(this); P.view = this;
        engine = new Engine(this, root, readAsset("engine.js"), readAsset("sc.js"), P);
        engine.adblock = prefs.getBoolean("adblock", true);
        P.engine = engine;
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars()); insetTop = s.top; insetBottom = s.bottom; android.graphics.Insets cu = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()); insetLeft = cu.left; insetRight = cu.right; }
            else { insetTop = in.getSystemWindowInsetTop(); insetBottom = in.getSystemWindowInsetBottom(); }
            applyInsets();
            return in;
        });
        applyOrientation(); wasLand = land();
        buildUi();
        tick.run();
        Ui.main.post(lyFrameTick);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        watchNetwork();
        Ui.main.postDelayed(() -> Ui.pool.execute(this::checkUpdate), 6000);
        Ui.pool.execute(Ui::trimDisk);
        handleIntent(getIntent());
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handleIntent(i); }

    /** Builds (or, after a theme change, rebuilds) every visible view; playback and the hidden helpers keep running. */
    void buildUi() {
        if (appBox != null) root.removeView(appBox);
        if (npBox != null) root.removeView(npBox);
        if (toastBox != null) root.removeView(toastBox);
        dropClip(); landscapeNP = false;
        tabRoots.clear(); stack.clear(); homeBody = null; searchBody = null; libBody = null; localBox = null; plBox = null;
        root.setBackgroundColor(Ui.BG);
        navColor(false);
        if (Build.VERSION.SDK_INT >= 29) { getWindow().setNavigationBarContrastEnforced(false); getWindow().setStatusBarContrastEnforced(false); }
        boolean land = land(); wasLand = land;
        appBox = land ? Ui.row(Gravity.TOP) : Ui.col(); appBox.setBackground(Ui.appBg(dom));
        root.addView(appBox, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        mainCol = appBox; sideBox = null;
        if (land) {   // like on Windows: a menu on the left, the pages and the mini player on the right
            sideBox = Ui.col(); sideBox.setPadding(Ui.dp(12), Ui.dp(14), Ui.dp(12), Ui.dp(12));
            sideBox.setBackgroundColor(Ui.glass() || Ui.aero() ? 0x33000000 : Ui.alpha(Ui.SURF | 0xFF000000, 0xFF));
            appBox.addView(sideBox, new LinearLayout.LayoutParams(Ui.dp(210), Ui.MATCH));
            mainCol = Ui.col(); appBox.addView(mainCol, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        }
        content = new FrameLayout(this);
        mainCol.addView(content, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        buildMini(); buildTabs(); buildNowPlaying();
        if (land) landNP();
        toastBox = new FrameLayout(this);
        root.addView(toastBox, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        applyInsets(); root.requestApplyInsets();
        showTab(tab);
        if (P.cur != null) {
            boolean wasOpen = npOpen; npOpen = false;
            lastArt = ""; onTrack();
            if (lyRes != null || lyMsgText != null) { if (lyRes != null) showLyrics(lyRes, lyNet, lyYtm); else lyMsg(lyMsgText); }
            if (wasOpen) { npOpen = true; npBox.setVisibility(View.VISIBLE); paintNP(); navColor(true); }
        }
    }
    void applyInsets() {
        if (appBox != null) appBox.setPadding(insetLeft, insetTop, insetRight, insetBottom);
        if (npBox != null) npBox.setPadding(insetLeft, 0, insetRight, 0);
        if (npTop != null) npTop.setPadding(Ui.dp(8), insetTop + Ui.dp(4), Ui.dp(8), 0);
        if (npPage != null) npPage.setPadding(0, 0, 0, insetBottom + Ui.dp(14));   // keep the controls clear of the gesture bar
        if (landscapeNP && npFlip != null) npFlip.setPadding(Ui.dp(22), insetTop + Ui.dp(14), Ui.dp(6), Ui.dp(14));
        if (npEnd != null) npEnd.setLayoutParams(new LinearLayout.LayoutParams(1, insetBottom + Ui.dp(28)));
        if (qBox != null) qBox.setPadding(0, insetTop, 0, insetBottom);
        if (lyFull != null) lyFull.setPadding(0, insetTop, 0, insetBottom);
    }

    // ═════════ navigation ═════════
    static final String[][] TABS = {{"home", "Главная", "home"}, {"search", "Поиск", "search"}, {"lib", "Медиатека", "library"}, {"settings", "Настройки", "gear"}};
    void buildTabs() {
        tabs = Ui.row(Gravity.CENTER);
        if (sideBox != null) { buildSide(); return; }
        switch (Ui.NAV_MODE) {
            case "top": {   // Holo: tabs under the status bar
                tabs.setBackgroundColor(0xFF0B0B0B);
                appBox.addView(tabs, 0, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(50)));
                break;
            }
            case "float": {   // Liquid Glass: a floating capsule
                tabs.setBackground(glassCapsule()); tabs.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(64)); lp.setMargins(Ui.dp(18), Ui.dp(2), Ui.dp(18), Ui.dp(10));
                appBox.addView(tabs, lp);
                break;
            }
            case "taskbar": {   // Windows 7: a dark glass taskbar with a light top edge
                GradientDrawable bar = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xE6324A63, 0xF0142436, 0xFA0A1622});
                View edge = new View(this); edge.setBackgroundColor(0x88B9DCFF);
                LinearLayout wrap = Ui.col(); wrap.addView(edge, new LinearLayout.LayoutParams(Ui.MATCH, 1)); wrap.addView(tabs, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(56))); wrap.setBackground(bar);
                tabs.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
                appBox.addView(wrap, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
                break;
            }
            default:
                tabs.setBackgroundColor(Ui.NAV);
                appBox.addView(tabs, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(62)));
        }
        paintTabs();
    }
    static android.graphics.drawable.Drawable glassCapsule() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x40FFFFFF, 0x1FFFFFFF});
        g.setCornerRadius(Ui.dp(32)); g.setStroke(Ui.dp(1), 0x4DFFFFFF);
        return g;
    }
    void paintTabsAlt() {
        boolean top = "top".equals(Ui.NAV_MODE);
        for (String[] t : TABS) {
            final String id = t[0]; boolean on = id.equals(tab);
            FrameLayout b = new FrameLayout(this);
            if (top) {   // Holo: caps text, a thick accent line under the open tab
                TextView l = Ui.line(t[1].toUpperCase(), 12.5f, on ? Ui.TEXT : Ui.MUTED, true); l.setGravity(Gravity.CENTER); l.setLetterSpacing(0.03f);
                b.addView(l, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
                View u = new View(this); u.setBackgroundColor(on ? Ui.ACCENT : 0x33FFFFFF);
                b.addView(u, new FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(on ? 4 : 1), Gravity.BOTTOM));
                b.setBackground(Ui.ripple(null, false));
            } else {     // Windows 7: icons on the taskbar, the open one in a glossy button
                FrameLayout ib = new FrameLayout(this);
                if (on) ib.setBackground(Ui.button(false, 0));
                ib.addView(Ui.icon(t[2], 26, on ? Color.WHITE : 0xDDE3F1FF), new FrameLayout.LayoutParams(Ui.dp(26), Ui.dp(26), Gravity.CENTER));
                b.addView(ib, new FrameLayout.LayoutParams(Ui.dp(64), Ui.dp(46), Gravity.CENTER));
                b.setContentDescription(t[1]);
            }
            Ui.clickable(b, () -> { if (id.equals(tab) && stack.size() > 1) { while (stack.size() > 1) stack.remove(stack.size() - 1); showTop(); } else showTab(id); });
            tabs.addView(b, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        }
    }
    /** Landscape "like on Windows": the app's name and the pages as a list on the left. */
    void buildSide() { paintSide(); }
    void paintSide() {
        sideBox.removeAllViews();
        LinearLayout brand = Ui.row(Gravity.CENTER_VERTICAL); brand.setPadding(Ui.dp(8), Ui.dp(4), 0, Ui.dp(18));
        brand.addView(Ui.icon("play", 22, Ui.ACCENT));
        TextView bt = Ui.line("YouPlay", 19, Ui.TEXT, true); bt.setTypeface(Ui.headFace()); bt.setPadding(Ui.dp(8), 0, 0, 0); brand.addView(bt);
        sideBox.addView(brand);
        for (String[] t : TABS) {
            final String id = t[0]; boolean on = id.equals(tab);
            LinearLayout r = Ui.row(Gravity.CENTER_VERTICAL); r.setPadding(Ui.dp(12), 0, Ui.dp(8), 0);
            r.setBackground(Ui.ripple(on ? (Ui.aero() ? Ui.button(false, 0) : Ui.round(Ui.alpha(Ui.ACCENT == 0xFFFFFFFF ? 0xFFFFFFFF : Ui.ACCENT, 0x2E), Ui.RC + 2)) : null, true));
            r.addView(Ui.icon(t[2], 22, on ? (Ui.ACCENT == 0xFFFFFFFF ? Ui.TEXT : Ui.ACCENT) : Ui.MUTED));
            TextView l = Ui.line(t[1], 15, on ? Ui.TEXT : Ui.MUTED, on); l.setPadding(Ui.dp(14), 0, 0, 0); r.addView(l, Ui.lpw(1));
            Ui.clickable(r, () -> { if (id.equals(tab) && stack.size() > 1) { while (stack.size() > 1) stack.remove(stack.size() - 1); showTop(); } else showTab(id); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(46)); lp.bottomMargin = Ui.dp(4);
            sideBox.addView(r, lp);
        }
    }
    /** Landscape player like on Windows: cover and controls on the left, lyrics on the right. */
    void landNP() {
        landscapeNP = true;
        View top = npTop, fit = npFlip, body = (View) npSeek.getParent();
        npPage.removeAllViews();
        npPage.setOrientation(LinearLayout.HORIZONTAL);
        // like the desktop player: a big cover on the left, the controls in the middle, the lyrics on the right
        ((View) fit).setPadding(Ui.dp(22), insetTop + Ui.dp(14), Ui.dp(6), Ui.dp(14));
        npPage.addView(fit, new LinearLayout.LayoutParams(0, Ui.MATCH, 0.9f));
        LinearLayout mid = Ui.col();
        mid.addView(top); mid.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1)); mid.addView(body); mid.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 0.4f));
        npPage.addView(mid, new LinearLayout.LayoutParams(0, Ui.MATCH, 1.2f));
        ((ViewGroup) lyCard.getParent()).removeView(lyCard);
        lyCard.setVisibility(View.VISIBLE);
        lyFrame.setLayoutParams(new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, Ui.MATCH, 0.95f); rl.setMargins(Ui.dp(8), insetTop + Ui.dp(14), Ui.dp(18), Ui.dp(4));
        npPage.addView(lyCard, rl);
        nextCard.setVisibility(View.GONE);
    }
    void paintTabs() {
        tabs.removeAllViews();
        if (sideBox != null) { paintSide(); return; }
        if ("top".equals(Ui.NAV_MODE) || "taskbar".equals(Ui.NAV_MODE)) { paintTabsAlt(); return; }
        for (String[] t : TABS) {
            final String id = t[0]; boolean on = id.equals(tab);
            LinearLayout b = Ui.col(); b.setGravity(Gravity.CENTER);
            FrameLayout ib = new FrameLayout(this);
            if (Ui.PILL_NAV && on) ib.setBackground(Ui.round(Ui.alpha(Ui.ACCENT, 0x33), 16));
            ib.addView(Ui.icon(t[2], 24, on ? (Ui.PILL_NAV ? Ui.ACCENT : Ui.TEXT) : Ui.MUTED), new FrameLayout.LayoutParams(Ui.dp(24), Ui.dp(24), Gravity.CENTER));
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(Ui.dp(56), Ui.dp(30)); il.gravity = Gravity.CENTER_HORIZONTAL;
            b.addView(ib, il);
            TextView l = Ui.line(t[1], 11, on ? Ui.TEXT : Ui.MUTED, on); l.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); ll.topMargin = Ui.dp(4);
            b.addView(l, ll);
            b.setBackground(Ui.ripple(null, false));
            Ui.clickable(b, () -> { if (id.equals(tab) && stack.size() > 1) { while (stack.size() > 1) stack.remove(stack.size() - 1); showTop(); } else showTab(id); });
            tabs.addView(b, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        }
    }
    void showTab(String id) {
        tab = id; stack.clear();
        View v = tabRoots.get(id);
        if (v == null || "settings".equals(id)) { v = build(id); tabRoots.put(id, v); }
        stack.add(v); showTop(); paintTabs();
    }
    View build(String id) {
        switch (id) { case "search": return searchScreen(); case "lib": return libScreen(); case "settings": return settingsScreen(); default: return homeScreen(); }
    }
    void push(View v) { stack.add(v); showTop(); }
    void showTop() {
        View v = stack.get(stack.size() - 1);
        if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        content.removeAllViews();
        content.addView(v, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        hideKeyboard();
    }
    @Override public void onBackPressed() {
        if (lyFull != null && lyFull.getVisibility() == View.VISIBLE) { closeLyrics(); return; }
        if (qBox != null && qBox.getVisibility() == View.VISIBLE) { qBox.setVisibility(View.GONE); return; }
        if (npOpen) { closeNP(); return; }
        if (stack.size() > 1) { stack.remove(stack.size() - 1); showTop(); return; }
        if (!"home".equals(tab)) { showTab("home"); return; }
        moveTaskToBack(true);
    }

    // ═════════ building blocks ═════════
    LinearLayout page() { LinearLayout c = Ui.col(); c.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(28)); return c; }
    ScrollView scroll(View inner) { ScrollView s = new ScrollView(this); s.setVerticalScrollBarEnabled(false); s.setOverScrollMode(View.OVER_SCROLL_NEVER); s.addView(inner); return s; }
    View header(String title, View right) {
        LinearLayout r = Ui.row(Gravity.CENTER_VERTICAL); r.setPadding(0, Ui.dp(8), 0, Ui.dp(16));
        TextView t = Ui.line(title, Ui.holo() ? 30 : Ui.glass() ? 30 : 26, Ui.TEXT, true); t.setLetterSpacing(Ui.holo() ? 0f : -0.02f); t.setTypeface(Ui.headFace());
        if (Ui.aero()) t.setShadowLayer(Ui.dp(8), 0, 0, 0xCC9FD8FF);   // the soft glow of Aero captions
        r.addView(t, Ui.lpw(1));
        if (right != null) r.addView(right);
        return r;
    }
    View sectionTitle(String s) { return themedTitle(s, 21, Ui.dp(22)); }
    /** Holo: small caps in the accent colour over a thin line; others: a bold heading. */
    View themedTitle(String s, float sp, int top) {
        if (Ui.holo()) {
            LinearLayout c = Ui.col(); c.setPadding(0, top, 0, Ui.dp(10));
            TextView t = Ui.line(s.toUpperCase(), 13.5f, Ui.ACCENT, true); t.setLetterSpacing(0.04f); t.setPadding(Ui.dp(2), 0, 0, Ui.dp(6)); c.addView(t);
            View line = new View(this); line.setBackgroundColor(Ui.alpha(Ui.ACCENT, 0x99)); c.addView(line, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(1)));
            return c;
        }
        TextView t = Ui.line(s, sp, Ui.TEXT, true); t.setLetterSpacing(-0.01f); t.setPadding(Ui.dp(2), top, 0, Ui.dp(12)); t.setTypeface(Ui.headFace());
        if (Ui.aero()) { t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp - 1); t.setShadowLayer(Ui.dp(6), 0, 0, 0x999FD8FF); }
        return t;
    }
    View note(String s) { TextView t = Ui.text(s, 14, Ui.MUTED, false); t.setGravity(Gravity.CENTER); t.setPadding(Ui.dp(12), Ui.dp(28), Ui.dp(12), Ui.dp(28)); t.setLineSpacing(0, 1.25f); return t; }
    View banner(String icon, String title, String sub, String btn, Runnable onClick) {
        LinearLayout b = Ui.row(Gravity.CENTER_VERTICAL);
        b.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        b.setBackground(Ui.card(Ui.RC + 4));
        b.addView(Ui.icon(icon, 24, Ui.ACCENT));
        LinearLayout t = Ui.col(); t.setPadding(Ui.dp(12), 0, Ui.dp(10), 0);
        t.addView(Ui.text(title, 14.5f, Ui.TEXT, true)); TextView s = Ui.text(sub, 12.5f, Ui.MUTED, false); s.setPadding(0, Ui.dp(3), 0, 0); t.addView(s);
        b.addView(t, Ui.lpw(1));
        if (btn != null) b.addView(Ui.pill(btn, true, onClick));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); lp.topMargin = Ui.dp(10); b.setLayoutParams(lp);
        return b;
    }
    View loading() { TextView t = Ui.text("Загружаю…", 14, Ui.MUTED, false); t.setGravity(Gravity.CENTER); t.setPadding(0, Ui.dp(40), 0, Ui.dp(40)); return t; }
    LinearLayout col(View... vs) { LinearLayout c = Ui.col(); for (View v : vs) c.addView(v); return c; }
    /** A cover with a placeholder icon underneath while the picture loads (or if there is none). */
    FrameLayout coverBox(String art, boolean round, String icon, int px, Ui.Got got) {
        FrameLayout f = new FrameLayout(this);
        float r = round ? -1 : Ui.RCOVER;
        f.setBackground(round ? oval(Ui.S2) : Ui.round(Ui.S2, Ui.RCOVER));
        f.addView(Ui.icon(icon, 30, Ui.FAINT), new FrameLayout.LayoutParams(Ui.dp(30), Ui.dp(30), Gravity.CENTER));
        ImageView img = Ui.cover(0, r); img.setBackground(null);
        f.addView(img, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        Ui.clip(f, r);
        Ui.load(img, art, px, got);
        return f;
    }
    static GradientDrawable oval(int c) { GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(c); return g; }

    /** A row for one track; reused by lists. */
    final class RowHolder {
        LinearLayout v; ImageView cover; TextView title, artist, badge; FrameLayout dots;
        RowHolder() {
            v = Ui.row(Gravity.CENTER_VERTICAL); v.setPadding(Ui.dp(16), Ui.dp(7), Ui.dp(4), Ui.dp(7));
            v.setBackground(Ui.ripple(new ColorDrawable(Color.TRANSPARENT), true));
            cover = Ui.cover(50, Ui.RCOVER); v.addView(cover);
            LinearLayout m = Ui.col(); m.setPadding(Ui.dp(12), 0, Ui.dp(6), 0);
            title = Ui.line("", 15.5f, Ui.TEXT, false);
            LinearLayout sub = Ui.row(Gravity.CENTER_VERTICAL); sub.setPadding(0, Ui.dp(5), 0, 0);
            badge = Ui.badge("yt"); sub.addView(badge);
            artist = Ui.line("", 13, Ui.MUTED, false); artist.setPadding(Ui.dp(6), 0, 0, 0); sub.addView(artist, Ui.lpw(1));
            m.addView(title); m.addView(sub);
            v.addView(m, Ui.lpw(1));
            dots = Ui.iconButton("dots", 44, 20, Ui.MUTED, 0, null); v.addView(dots);
            v.setTag(this);
        }
        void bind(final Track t, final List<Track> list, final int index, final String name, final JSONObject pl) {
            title.setText(t.title);
            String a = t.artist; if (t.duration > 0) a = a + (a.isEmpty() ? "" : " • ") + Ui.fmt(t.duration); else if (!t.durText.isEmpty()) a = a + (a.isEmpty() ? "" : " • ") + t.durText;
            artist.setText(a);
            boolean on = P.cur != null && P.cur.key().equals(t.key());
            title.setTextColor(on ? Ui.ACCENT : Ui.TEXT);
            String b = "yt".equals(t.src) && "video".equals(t.kind) ? "Клип" : Ui.srcLabel(t.src);
            Ui.paintBadge(badge, b, Ui.srcColor(t.src));
            Ui.load(cover, t.art, Ui.dp(50) * 2);
            v.setOnClickListener(x -> { if (t.playable()) playList(list, index, name); else if (t.browse != null) openBrowse(t.browse, t.title, t.art); });
            dots.setOnClickListener(x -> trackMenu(t, pl));
        }
    }
    View trackRow(Track t, List<Track> list, int i, String name, JSONObject pl) { RowHolder h = new RowHolder(); h.v.setPadding(0, Ui.dp(7), 0, Ui.dp(7)); h.bind(t, list, i, name, pl); return h.v; }
    class Tracks extends BaseAdapter {
        List<Track> items; String name; JSONObject pl;
        Tracks(List<Track> items, String name, JSONObject pl) { this.items = items; this.name = name; this.pl = pl; }
        public int getCount() { return items.size(); }
        public Object getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View conv, ViewGroup parent) {
            RowHolder h = conv != null && conv.getTag() instanceof RowHolder ? (RowHolder) conv.getTag() : new RowHolder();
            h.bind(items.get(i), items, i, name, pl);
            return h.v;
        }
    }
    ListView list(View headerView, List<Track> items, String name, JSONObject pl) {
        ListView lv = new ListView(this);
        lv.setDivider(null); lv.setSelector(new ColorDrawable(Color.TRANSPARENT)); lv.setVerticalScrollBarEnabled(false); lv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        lv.setClipToPadding(false); lv.setPadding(0, 0, 0, Ui.dp(16));
        if (headerView != null) lv.addHeaderView(headerView, null, false);
        lv.setAdapter(new Tracks(items, name, pl));
        return lv;
    }
    View cards(final List<Track> items, final String name) {
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout r = Ui.row(Gravity.TOP);
        for (int i = 0; i < items.size(); i++) {
            final Track t = items.get(i);
            LinearLayout c = Ui.col();
            c.addView(coverBox(t.art, t.round || "artist".equals(t.kind), t.round || "artist".equals(t.kind) ? "user" : "music", Ui.dp(150) * 2, null), new LinearLayout.LayoutParams(Ui.dp(150), Ui.dp(150)));
            TextView a = Ui.line(t.title, 14, Ui.TEXT, true); a.setPadding(0, Ui.dp(9), 0, 0); if (t.round) a.setGravity(Gravity.CENTER_HORIZONTAL); c.addView(a, new LinearLayout.LayoutParams(Ui.dp(150), Ui.WRAP));
            TextView b = Ui.lines(t.round ? "Исполнитель" : t.artist, 12.5f, Ui.MUTED, false, 2); b.setPadding(0, Ui.dp(4), 0, 0); b.setLineSpacing(0, 1.1f); if (t.round) b.setGravity(Gravity.CENTER_HORIZONTAL); c.addView(b, new LinearLayout.LayoutParams(Ui.dp(150), Ui.WRAP));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP); lp.rightMargin = Ui.dp(14);
            Ui.clickable(c, () -> {
                if (t.playable()) { List<Track> songs = new ArrayList<>(); for (Track x : items) if (x.playable()) songs.add(x); playList(songs, songs.indexOf(t), name); }
                else if (t.browse != null) openBrowse(t.browse, t.title, t.art);
            });
            r.addView(c, lp);
        }
        hs.addView(r);
        return hs;
    }
    GradientDrawable heroBg(int c) { return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.shade(c, 0.42f, 0.3f, 0.8f), Ui.shade(c, 0.2f, 0.3f, 0.8f), Ui.BG}); }
    GradientDrawable gradient(int c) {
        int dark = Color.rgb(Color.red(c) * 45 / 100, Color.green(c) * 45 / 100, Color.blue(c) * 45 / 100);
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c, dark});
    }
    /** The top of a page (album, playlist, likes): a big cover on a colour taken from it, title, buttons. */
    LinearLayout hero(String art, String iconName, int coverBg, String small, String title, String sub, Runnable play, Runnable shuffle, String moreIcon, Runnable more) {
        final LinearLayout h = Ui.col(); h.setPadding(Ui.dp(16), Ui.dp(6), Ui.dp(16), Ui.dp(8));
        h.setBackground(heroBg(coverBg));
        LinearLayout top = Ui.row(Gravity.CENTER_VERTICAL);
        top.addView(Ui.iconButton("back", 44, 24, Ui.TEXT, 0x33000000, this::onBackPressed));
        h.addView(top);
        FrameLayout cv;
        if (art != null && !art.isEmpty()) cv = coverBox(art, false, iconName, Ui.dp(230) * 2, b -> { if (b != null) h.setBackground(heroBg(Ui.dominant(b, coverBg))); });
        else { cv = new FrameLayout(this); cv.setBackground(gradient(coverBg)); cv.addView(Ui.icon(iconName, 72, Color.WHITE), new FrameLayout.LayoutParams(Ui.dp(72), Ui.dp(72), Gravity.CENTER)); Ui.clip(cv, Ui.RCOVER); }
        cv.setElevation(Ui.dp(10));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(230), Ui.dp(230)); cl.gravity = Gravity.CENTER_HORIZONTAL; cl.topMargin = Ui.dp(4); h.addView(cv, cl);
        TextView t = Ui.lines(title, 25, Ui.TEXT, true, 2); t.setPadding(0, Ui.dp(22), 0, 0); t.setLetterSpacing(-0.015f); h.addView(t);
        TextView s = Ui.line(small, 13, Ui.TEXT, true); s.setPadding(0, Ui.dp(8), 0, 0); h.addView(s);
        if (sub != null) { TextView st = Ui.lines(sub, 13, Ui.MUTED, false, 2); st.setPadding(0, Ui.dp(4), 0, 0); h.addView(st); }
        if (play != null) {
            LinearLayout br = Ui.row(Gravity.CENTER_VERTICAL); br.setPadding(0, Ui.dp(8), 0, Ui.dp(4));
            if (shuffle != null) br.addView(Ui.iconButton("shuffle", 44, 26, Ui.MUTED, 0, shuffle));
            if (more != null) br.addView(Ui.iconButton(moreIcon, 44, 24, Ui.MUTED, 0, more));
            br.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            br.addView(Ui.iconButton("play", 58, 28, Ui.onAccent(), Ui.ACCENT, play));
            h.addView(br);
        } else h.addView(Ui.space(1, 12));
        return h;
    }

    // ═════════ Главная ═════════
    LinearLayout homeBody;
    View homeScreen() {
        LinearLayout c = page();
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        c.addView(header(hr < 6 ? "Доброй ночи" : hr < 12 ? "Доброе утро" : hr < 18 ? "Добрый день" : "Добрый вечер",
            Ui.iconButton("gear", 44, 24, Ui.TEXT, 0, () -> showTab("settings"))));
        homeBody = Ui.col(); c.addView(homeBody);
        paintHome(cached("home"));
        engine.eng("home", d -> { if (d.optJSONArray("sections") != null && d.optJSONArray("sections").length() > 0) { prefs.edit().putString("home", d.toString()).apply(); paintHome(d); } else if (cached("home") == null) paintHome(null); });
        return scroll(c);
    }
    JSONObject cached(String k) { try { String s = prefs.getString(k, null); return s == null ? null : new JSONObject(s); } catch (Exception e) { return null; } }
    /** Small two-column tiles of what played recently (the first thing on the home screen). */
    View quickGrid(final List<Track> items) {
        LinearLayout g = Ui.col();
        int n = Math.min(8, items.size()); n -= n % 2; if (n == 0) n = Math.min(2, items.size());
        for (int i = 0; i < n; i += 2) {
            LinearLayout r = Ui.row(Gravity.CENTER_VERTICAL);
            for (int k = i; k < i + 2; k++) {
                if (k >= n) { r.addView(new View(this), new LinearLayout.LayoutParams(0, Ui.dp(56), 1)); continue; }
                final Track t = items.get(k); final int idx = k;
                LinearLayout q = Ui.row(Gravity.CENTER_VERTICAL);
                q.setBackground(Ui.ripple(Ui.round(Ui.alpha(Color.WHITE, 0x1A), Ui.RCOVER), true));
                ImageView img = Ui.cover(0, 0); img.setBackground(Ui.round(Ui.S3, 0)); Ui.load(img, t.art, Ui.dp(56) * 2);
                q.addView(img, new LinearLayout.LayoutParams(Ui.dp(56), Ui.dp(56)));
                TextView tt = Ui.lines(t.title, 13, Ui.TEXT, true, 2); tt.setPadding(Ui.dp(10), 0, Ui.dp(8), 0);
                q.addView(tt, Ui.lpw(1));
                Ui.clip(q, Ui.RCOVER);
                Ui.clickable(q, () -> playList(items, idx, "Недавно играло"));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(56), 1);
                if (k == i) lp.rightMargin = Ui.dp(8);
                r.addView(q, lp);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); rl.bottomMargin = Ui.dp(8);
            g.addView(r, rl);
        }
        return g;
    }
    void paintHome(JSONObject d) {
        if (homeBody == null) return;
        homeBody.removeAllViews();
        if (!online) homeBody.addView(banner("music", "Нет интернета", "Музыка с телефона играет без сети", "Открыть", () -> { showTab("lib"); openLocal(); }));
        List<Track> recent = Track.list(jarr("recent"), "yt");
        if (!recent.isEmpty()) {
            homeBody.addView(quickGrid(recent));
            if (recent.size() > 8) { homeBody.addView(sectionTitle("Недавно играло")); homeBody.addView(cards(recent, "Недавно играло")); }
        }
        if (d == null) { homeBody.addView(online ? loading() : note("Подключитесь к интернету, чтобы увидеть подборки")); return; }
        JSONArray secs = d.optJSONArray("sections");
        for (int i = 0; secs != null && i < secs.length(); i++) {
            JSONObject s = secs.optJSONObject(i); if (s == null) continue;
            String title = s.optString("title", ""); if (title.isEmpty()) title = "Для вас";
            List<Track> items = Track.list(s.optJSONArray("items"), "yt");
            if (items.isEmpty()) continue;
            homeBody.addView(sectionTitle(title));
            if ("cards".equals(s.optString("layout"))) homeBody.addView(cards(items, title));
            else { List<Track> top = new ArrayList<>(items.subList(0, Math.min(5, items.size()))); for (int k = 0; k < top.size(); k++) homeBody.addView(trackRow(top.get(k), top, k, title, null)); }
        }
    }

    // ═════════ Поиск ═════════
    LinearLayout searchBody; EditText searchField; String searchFilter = "all"; List<Track> sYt, sSc, sLocal = new ArrayList<>(), sMore; int searchSeq = 0;
    static final Object[][] GENRES = {{"Поп", 0xFFDC148C}, {"Хип-хоп", 0xFFBA5D07}, {"Рок", 0xFFE91429}, {"Электроника", 0xFF0D73EC}, {"Русский рэп", 0xFF8D67AB}, {"Инди", 0xFF608108},
        {"Фонк", 0xFF27856A}, {"Чилл", 0xFF477D95}, {"Для тренировки", 0xFFE8115B}, {"Лоу-фай", 0xFF503750}, {"Джаз", 0xFF1E3264}, {"Классика", 0xFF7D4B32}};
    View searchScreen() {
        LinearLayout c = page();
        c.addView(header("Поиск", null));
        LinearLayout box = Ui.row(Gravity.CENTER_VERTICAL); box.setPadding(Ui.dp(14), 0, Ui.dp(4), 0); box.setBackground(Ui.round(Ui.FIELD, Ui.RC));
        box.addView(Ui.icon("search", 22, Ui.FIELD_TEXT));
        searchField = new EditText(this);
        searchField.setHint("Что хотите послушать?"); searchField.setHintTextColor(Ui.alpha(Ui.FIELD_TEXT, 0x99)); searchField.setTextColor(Ui.FIELD_TEXT); searchField.setTextSize(16);
        searchField.setBackground(null); searchField.setSingleLine(true); searchField.setImeOptions(EditorInfo.IME_ACTION_SEARCH); searchField.setInputType(InputType.TYPE_CLASS_TEXT);
        searchField.setPadding(Ui.dp(10), 0, 0, 0);
        box.addView(searchField, new LinearLayout.LayoutParams(0, Ui.dp(48), 1));
        box.addView(Ui.iconButton("close", 40, 18, Ui.FIELD_TEXT, 0, () -> { searchField.setText(""); searchSeq++; paintSearchStart(); searchField.requestFocus(); showKeyboard(searchField); }));
        c.addView(box);
        searchField.setOnEditorActionListener((v, a, e) -> { if (a == EditorInfo.IME_ACTION_SEARCH || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) { doSearch(v.getText().toString().trim()); return true; } return false; });
        searchBody = Ui.col(); c.addView(searchBody);
        paintSearchStart();
        return scroll(c);
    }
    void paintSearchStart() {
        if (searchBody == null) return;
        searchBody.removeAllViews();
        JSONArray hist = jarr("searches");
        if (hist.length() > 0) {
            searchBody.addView(sectionTitle("Недавние запросы"));
            for (int i = 0; i < Math.min(5, hist.length()); i++) {
                final String q = hist.optString(i);
                LinearLayout r = Ui.row(Gravity.CENTER_VERTICAL); r.setBackground(Ui.ripple(new ColorDrawable(Color.TRANSPARENT), true));
                FrameLayout ic = new FrameLayout(this); ic.setBackground(Ui.round(Ui.S2, Ui.RCOVER)); ic.addView(Ui.icon("search", 22, Ui.MUTED), new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
                r.addView(ic, new LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(48)));
                TextView t = Ui.line(q, 15.5f, Ui.TEXT, false); t.setPadding(Ui.dp(12), 0, 0, 0); r.addView(t, Ui.lpw(1));
                r.addView(Ui.iconButton("close", 40, 16, Ui.MUTED, 0, () -> { JSONArray a = jarr("searches"), n = new JSONArray(); for (int k = 0; k < a.length(); k++) if (!q.equals(a.optString(k))) n.put(a.optString(k)); prefs.edit().putString("searches", n.toString()).apply(); paintSearchStart(); }));
                Ui.clickable(r, () -> { searchField.setText(q); doSearch(q); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(60)); r.setLayoutParams(lp);
                searchBody.addView(r);
            }
        }
        searchBody.addView(sectionTitle("Жанры и настроения"));
        int w = (getResources().getDisplayMetrics().widthPixels - Ui.dp(32 + 10)) / 2;
        for (int i = 0; i < GENRES.length; i += 2) {
            LinearLayout r = Ui.row(Gravity.TOP);
            for (int k = i; k < i + 2 && k < GENRES.length; k++) {
                final String g = (String) GENRES[k][0]; int col = (Integer) GENRES[k][1];
                FrameLayout tile = new FrameLayout(this); tile.setBackground(Ui.ripple(Ui.round(col, Ui.RC + 2), true));
                TextView t = Ui.lines(g, 17, Color.WHITE, true, 2); t.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), 0);
                tile.addView(t, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
                ImageView deco = Ui.icon(k % 3 == 0 ? "music" : k % 3 == 1 ? "lyrics" : "eq", 56, 0x55FFFFFF); deco.setRotation(22);
                FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(56), Ui.dp(56), Gravity.BOTTOM | Gravity.END); dl.rightMargin = -Ui.dp(6); dl.bottomMargin = -Ui.dp(4);
                tile.addView(deco, dl); Ui.clip(tile, Ui.RC + 2);
                Ui.clickable(tile, () -> { searchField.setText(g); doSearch(g); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, Ui.dp(96)); if (k == i) lp.rightMargin = Ui.dp(10);
                r.addView(tile, lp);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); rl.bottomMargin = Ui.dp(10);
            searchBody.addView(r, rl);
        }
    }
    void doSearch(final String q) {
        if (q.isEmpty()) return;
        hideKeyboard();
        if (openLink(q)) { searchField.setText(""); return; }
        JSONArray h = jarr("searches"), n = new JSONArray(); n.put(q); for (int i = 0; i < h.length() && n.length() < 12; i++) if (!q.equalsIgnoreCase(h.optString(i))) n.put(h.optString(i));
        prefs.edit().putString("searches", n.toString()).apply();
        final int my = ++searchSeq;
        sYt = null; sSc = null; sMore = new ArrayList<>(); sLocal = new ArrayList<>();
        String ql = q.toLowerCase();
        for (Track t : localTracks()) if ((t.title + " " + t.artist).toLowerCase().contains(ql)) sLocal.add(t);
        if (!online) { sYt = new ArrayList<>(); sSc = new ArrayList<>(); paintSearch(q); return; }
        paintSearch(q);
        engine.eng("search", d -> { if (my != searchSeq) return; sYt = Track.list(d.optJSONArray("tracks"), "yt"); sMore = Track.list(d.optJSONArray("more"), "yt"); paintSearch(q); }, "q", q);
        engine.sc("search", q, d -> { if (my != searchSeq) return; sSc = Track.list(d.optJSONArray("items"), "sc"); for (Track t : sSc) t.src = "sc"; paintSearch(q); });
        Ui.main.postDelayed(() -> { if (my == searchSeq && sSc == null) { sSc = new ArrayList<>(); paintSearch(q); } }, 25000);
    }
    void paintSearch(final String q) {
        searchBody.removeAllViews();
        LinearLayout chips = Ui.row(Gravity.CENTER_VERTICAL); chips.setPadding(0, Ui.dp(14), 0, Ui.dp(4));
        String[][] fs = {{"all", "Всё"}, {"yt", "YouTube"}, {"sc", "SoundCloud"}, {"local", "Файлы"}};
        for (String[] f : fs) {
            final String id = f[0];
            int n = "yt".equals(id) ? (sYt == null ? -1 : sYt.size()) : "sc".equals(id) ? (sSc == null ? -1 : sSc.size()) : "local".equals(id) ? sLocal.size() : -2;
            TextView ch = Ui.chip(f[1] + (n >= 0 ? "  " + n : n == -1 ? "  …" : ""), id.equals(searchFilter));
            Ui.clickable(ch, () -> { searchFilter = id; paintSearch(q); });
            chips.addView(ch);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(chips); searchBody.addView(hs);
        if (("all".equals(searchFilter) || "yt".equals(searchFilter)) && sMore != null && !sMore.isEmpty()) { searchBody.addView(sectionTitle("Альбомы и исполнители")); searchBody.addView(cards(new ArrayList<>(sMore.subList(0, Math.min(12, sMore.size()))), q)); }
        List<Track> merged = new ArrayList<>();
        List<Track> a = "sc".equals(searchFilter) || "local".equals(searchFilter) || sYt == null ? new ArrayList<Track>() : sYt;
        List<Track> b = "yt".equals(searchFilter) || "local".equals(searchFilter) || sSc == null ? new ArrayList<Track>() : sSc;
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) { if (i < a.size() && !isDisliked(a.get(i))) merged.add(a.get(i)); if (i < b.size() && !isDisliked(b.get(i))) merged.add(b.get(i)); }
        if ("local".equals(searchFilter)) merged.addAll(sLocal); else if ("all".equals(searchFilter)) merged.addAll(sLocal.subList(0, Math.min(5, sLocal.size())));
        if (!merged.isEmpty()) searchBody.addView(sectionTitle("Треки"));
        for (int i = 0; i < merged.size(); i++) searchBody.addView(trackRow(merged.get(i), merged, i, "Поиск: " + q, null));
        if (merged.isEmpty()) searchBody.addView(sYt == null || sSc == null ? loading() : note("Ничего не нашлось"));
    }

    // ═════════ Медиатека ═════════
    JSONObject plYt, plSc; long plAt = 0; boolean plBusy = false; String libFilter = "all";
    LinearLayout libBody;
    View libScreen() {
        LinearLayout c = page();
        c.addView(header("Медиатека", Ui.iconButton("plus", 44, 26, Ui.TEXT, 0, () -> createPlaylist(null))));
        libBody = Ui.col(); c.addView(libBody);
        paintLib();
        loadRemotePlaylists(false, this::paintLib);
        return scroll(c);
    }
    void loadRemotePlaylists(boolean force, final Runnable done) {
        if (!online || plBusy || (!force && plAt > 0 && System.currentTimeMillis() - plAt < 5 * 60000)) { if (done != null) done.run(); return; }
        plBusy = true;
        final int[] left = {2};
        final Runnable fin = () -> { if (--left[0] == 0) { plBusy = false; plAt = System.currentTimeMillis(); if (done != null) done.run(); } };
        engine.eng("playlists", d -> { plYt = d; fin.run(); });
        engine.sc("sets", "", d -> { plSc = d; if (d.has("login")) { scLogin = d.optBoolean("login"); scChecked = true; } fin.run(); });
    }
    void paintLib() {
        if (libBody == null) return;
        libBody.removeAllViews();
        LinearLayout chips = Ui.row(Gravity.CENTER_VERTICAL); chips.setPadding(0, 0, 0, Ui.dp(10));
        String[][] fs = {{"all", "Всё"}, {"yp", "YouPlay"}, {"yt", "YouTube"}, {"sc", "SoundCloud"}};
        for (String[] f : fs) { final String id = f[0]; TextView ch = Ui.chip(f[1], id.equals(libFilter)); Ui.clickable(ch, () -> { libFilter = id; paintLib(); }); chips.addView(ch); }
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(chips); libBody.addView(hs);
        if ("all".equals(libFilter) || "yp".equals(libFilter)) {
            JSONObject lc = cached("likes"); int nl = (lc == null || lc.optJSONArray("yt") == null ? 0 : lc.optJSONArray("yt").length()) + (lc == null || lc.optJSONArray("sc") == null ? 0 : lc.optJSONArray("sc").length());
            libBody.addView(libRow(null, "heart", Ui.ACCENT, "Любимое", "Плейлист • " + (nl > 0 ? nl + " тр." : "YouTube и SoundCloud"), false, this::openLikes));
            libBody.addView(libRow(null, "phone", 0xFF4B4B4B, "Моя музыка", "Файлы на телефоне • без интернета", false, this::openLocal));
            JSONArray pls = jarr("playlists");
            for (int i = 0; i < pls.length(); i++) {
                final JSONObject p = pls.optJSONObject(i); if (p == null) continue;
                JSONArray items = p.optJSONArray("items");
                libBody.addView(libRow(firstArt(items), "library", 0xFF4B4B4B, p.optString("name"), "Плейлист • YouPlay • " + (items == null ? 0 : items.length()) + " тр.", false, () -> openPlaylist(p.optString("id"))));
            }
        }
        if (("all".equals(libFilter) || "yt".equals(libFilter)) && plYt != null && plYt.optJSONArray("items") != null) {
            JSONArray a = plYt.optJSONArray("items");
            for (int i = 0; i < a.length(); i++) { final JSONObject p = a.optJSONObject(i); libBody.addView(libRow(p.optString("art"), "yt", Ui.YT, p.optString("title"), "Плейлист • YouTube Music" + (p.optString("sub").isEmpty() ? "" : " • " + p.optString("sub")), false, () -> openBrowse(p.optString("browse"), p.optString("title"), p.optString("art")))); }
        }
        if (("all".equals(libFilter) || "sc".equals(libFilter)) && plSc != null && plSc.optJSONArray("items") != null) {
            JSONArray a = plSc.optJSONArray("items");
            for (int i = 0; i < a.length(); i++) { final JSONObject p = a.optJSONObject(i); libBody.addView(libRow(p.optString("art"), "cloud", Ui.SC, p.optString("title"), "Плейлист • SoundCloud • " + p.optInt("count") + " тр.", false, () -> openScSet(p.optString("url"), p.optString("title"), p.optString("art")))); }
        }
        libBody.addView(libRow(null, "plus", 0, "Новый плейлист", "YouPlay, YouTube Music или SoundCloud", false, () -> createPlaylist(null)));
        if (plBusy && plAt == 0) libBody.addView(loading());
        boolean ytOut = plYt != null && plYt.has("login") && !plYt.optBoolean("login", true), scOut = plSc != null && plSc.has("login") && !plSc.optBoolean("login", true);
        if ((ytOut && !"sc".equals(libFilter)) || (scOut && !"yt".equals(libFilter)))
            libBody.addView(banner("user", "Подключите аккаунты", (ytOut ? "YouTube Music " : "") + (ytOut && scOut ? "и " : "") + (scOut ? "SoundCloud " : "") + "— тогда здесь будут ваши плейлисты", "Войти", () -> showTab("settings")));
    }
    String firstArt(JSONArray items) { for (int i = 0; items != null && i < items.length(); i++) { String a = items.optJSONObject(i).optString("art"); if (!a.isEmpty()) return a; } return null; }
    View libRow(String art, String icon, int bg, String title, String sub, boolean round, Runnable onClick) {
        LinearLayout r = Ui.row(Gravity.CENTER_VERTICAL); r.setBackground(Ui.ripple(new ColorDrawable(Color.TRANSPARENT), true));
        FrameLayout cv;
        if (art != null && !art.isEmpty()) cv = coverBox(art, round, icon, Ui.dp(64) * 2, null);
        else {
            cv = new FrameLayout(this);
            if (bg == 0) { cv.setBackground(Ui.round(Ui.S2, Ui.RCOVER)); cv.addView(Ui.icon(icon, 28, Ui.MUTED), new FrameLayout.LayoutParams(Ui.dp(28), Ui.dp(28), Gravity.CENTER)); }
            else { cv.setBackground(gradient(bg)); cv.addView(Ui.icon(icon, 28, Color.WHITE), new FrameLayout.LayoutParams(Ui.dp(28), Ui.dp(28), Gravity.CENTER)); }
            Ui.clip(cv, Ui.RCOVER);
        }
        r.addView(cv, new LinearLayout.LayoutParams(Ui.dp(64), Ui.dp(64)));
        LinearLayout m = Ui.col(); m.setPadding(Ui.dp(14), 0, Ui.dp(8), 0);
        m.addView(Ui.line(title, 16, Ui.TEXT, false)); TextView s = Ui.line(sub, 13, Ui.MUTED, false); s.setPadding(0, Ui.dp(5), 0, 0); m.addView(s);
        r.addView(m, Ui.lpw(1));
        Ui.clickable(r, onClick);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(80)); r.setLayoutParams(lp);
        return r;
    }

    // ═════════ Любимое ═════════
    void openLikes() {
        final FrameLayout box = new FrameLayout(this);
        push(box);
        final Runnable paint = () -> {
            final List<Track> all = mergedLikes();
            JSONObject lc = cached("likes");
            int ny = lc == null || lc.optJSONArray("yt") == null ? 0 : lc.optJSONArray("yt").length(), ns = lc == null || lc.optJSONArray("sc") == null ? 0 : lc.optJSONArray("sc").length();
            LinearLayout head = hero(null, "heart", Ui.ACCENT, "Плейлист • " + all.size() + " тр.", "Любимое", "YouPlay " + myLikes().length() + " · YouTube " + ny + " · SoundCloud " + (scChecked && !scLogin ? "не подключён" : String.valueOf(ns)),
                () -> playList(all, 0, "Любимое"), () -> { List<Track> s = new ArrayList<>(all); Collections.shuffle(s); playList(s, 0, "Любимое"); },
                "update", () -> { toast("Обновляю лайки…"); loadLikes(true, null); });
            if (engineReady && !account.optBoolean("signedIn")) head.addView(banner("yt", "Можно без входа", "Сердечко сохраняет треки здесь. Войдите в YouTube Music, если хотите видеть и лайки оттуда", "Войти", this::googleLogin));
            if (scChecked && !scLogin) head.addView(banner("cloud", "Подключите SoundCloud", "Лайки обоих сервисов соберутся по датам", "Войти", this::scLoginDialog));
            box.removeAllViews();
            box.addView(all.isEmpty() ? scroll(col(head, note(lc == null ? "Загружаю лайки…" : "Пока пусто. Лайкайте треки сердечком."))) : list(head, all, "Любимое", null));
        };
        paint.run();
        loadLikes(false, paint);
    }
    void loadLikes(boolean force, final Runnable done) {
        JSONObject lc = cached("likes");
        if (!online || (!force && lc != null && System.currentTimeMillis() - lc.optLong("at") < 10 * 60000)) { if (done != null) done.run(); return; }
        final JSONObject out = lc == null ? new JSONObject() : lc;
        final int[] left = {2};
        final Runnable fin = () -> { if (--left[0] == 0) { try { out.put("at", System.currentTimeMillis()); } catch (Exception ignored) {} prefs.edit().putString("likes", out.toString()).apply(); if (done != null) done.run(); } };
        engine.eng("likes", d -> { try { if (d.optJSONArray("tracks") != null) out.put("yt", d.optJSONArray("tracks")); } catch (Exception ignored) {} fin.run(); });
        engine.sc("likes", "", d -> { try { if (d.has("login")) { scLogin = d.optBoolean("login"); scChecked = true; scUser = d.optString("user", scUser); } if (d.optJSONArray("items") != null) out.put("sc", d.optJSONArray("items")); else if (d.has("login") && !d.optBoolean("login")) out.put("sc", new JSONArray()); } catch (Exception ignored) {} fin.run(); });
    }
    List<Track> mergedLikes() {
        JSONObject lc = cached("likes");
        List<Track> yt = Track.list(lc == null ? null : lc.optJSONArray("yt"), "yt"), sc = Track.list(lc == null ? null : lc.optJSONArray("sc"), "sc");
        for (Track t : sc) t.src = "sc";
        final Map<Track, Long> when = new HashMap<>();
        long oldest = System.currentTimeMillis();
        for (Track t : sc) { long ms = parseIso(t.likedAt); when.put(t, ms); if (ms > 0 && ms < oldest) oldest = ms; }
        long top = System.currentTimeMillis();
        for (int i = 0; i < yt.size(); i++) when.put(yt.get(i), top - (yt.size() > 1 ? (long) ((double) i / (yt.size() - 1) * (top - oldest)) : 0));
        List<Track> mine = Track.list(myLikes(), "yt");
        for (Track t : mine) { long ms = parseIso(t.likedAt); when.put(t, ms > 0 ? ms : top); }
        List<Track> all = new ArrayList<>(); all.addAll(mine); all.addAll(yt); all.addAll(sc);
        Collections.sort(all, (a, b) -> Long.compare(when.containsKey(b) ? when.get(b) : 0L, when.containsKey(a) ? when.get(a) : 0L));
        List<Track> out = new ArrayList<>(); java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (Track t : all) if (!isDisliked(t) && seen.add(t.key())) out.add(t);
        return out;
    }
    static long parseIso(String s) { try { return s == null ? 0 : java.time.Instant.parse(s).toEpochMilli(); } catch (Exception e) { return 0; } }
    boolean scLiked(String url) { JSONObject lc = cached("likes"); JSONArray a = lc == null ? null : lc.optJSONArray("sc"); for (int i = 0; a != null && i < a.length(); i++) if (url != null && url.equals(a.optJSONObject(i).optString("url"))) return true; return false; }

    // ═════════ Моя музыка ═════════
    boolean audioAllowed() { return checkSelfPermission(Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED; }
    List<Track> localTracks() {
        List<Track> out = new ArrayList<>();
        if (!audioAllowed()) return out;
        String[] cols = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID};
        try (Cursor c = getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.ARTIST + " COLLATE NOCASE, " + MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")) {
            while (c != null && c.moveToNext()) {
                Track t = new Track(); t.src = "local"; t.id = String.valueOf(c.getLong(0));
                t.title = c.getString(1) == null ? "Без названия" : c.getString(1);
                String a = c.getString(2); t.artist = a == null || "<unknown>".equals(a) ? "Неизвестный исполнитель" : a;
                t.duration = c.getLong(3) / 1000.0; t.art = "art:" + c.getLong(4);
                out.add(t);
            }
        } catch (Exception ignored) {}
        return out;
    }
    FrameLayout localBox;
    void openLocal() { localBox = new FrameLayout(this); push(localBox); paintLocal(); }
    void paintLocal() {
        if (localBox == null) return;
        localBox.removeAllViews();
        final List<Track> l = localTracks();
        LinearLayout head = hero(null, "phone", 0xFF4B4B4B, "Работает без интернета", "Моя музыка", audioAllowed() ? l.size() + " треков на телефоне" : "Нужен доступ к музыке",
            l.isEmpty() ? null : (Runnable) () -> playList(l, 0, "Моя музыка"), () -> { List<Track> s = new ArrayList<>(l); Collections.shuffle(s); playList(s, 0, "Моя музыка"); }, null, null);
        if (!audioAllowed()) { head.addView(banner("music", "Разрешите доступ к аудио", "YouPlay покажет и сыграет музыку с телефона", "Разрешить", () -> requestPermissions(new String[]{Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE}, 2))); localBox.addView(scroll(head)); return; }
        localBox.addView(l.isEmpty() ? scroll(col(head, note("На телефоне нет музыкальных файлов"))) : list(head, l, "Моя музыка", null));
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { if (code == 2) paintLocal(); }
    Bitmap albumArt(String url, int px) {
        try {
            long album = Long.parseLong(url.substring(4));
            Uri u = ContentUris.withAppendedId(MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI, album);
            if (Build.VERSION.SDK_INT >= 29) return getContentResolver().loadThumbnail(u, new Size(px, px), null);
            return BitmapFactory.decodeStream(getContentResolver().openInputStream(ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), album)));
        } catch (Exception e) { return null; }
    }

    // ═════════ pages: YouTube album/playlist/artist, YouPlay playlist, SoundCloud playlist ═════════
    void openBrowse(final String href, final String title, final String art) {
        final FrameLayout box = new FrameLayout(this); box.addView(scroll(col(hero(art, "yt", 0xFF4B4B4B, "YouTube Music", title, "Загружаю…", null, null, null, null), loading())));
        push(box);
        engine.eng("browse", d -> {
            final List<Track> l = new ArrayList<>(); for (Track t : Track.list(d.optJSONArray("tracks"), "yt")) if (!isDisliked(t)) l.add(t);
            String a2 = art == null || art.isEmpty() ? d.optString("art") : art;
            String t2 = d.optString("title", ""); if (t2.isEmpty()) t2 = title;
            View head = hero(a2, "yt", 0xFF4B4B4B, "YouTube Music", t2, d.optString("subtitle", "").isEmpty() ? l.size() + " треков" : d.optString("subtitle"),
                l.isEmpty() ? null : (Runnable) () -> playList(l, 0, title), () -> { List<Track> s = new ArrayList<>(l); Collections.shuffle(s); playList(s, 0, title); }, null, null);
            box.removeAllViews();
            if (!l.isEmpty()) { box.addView(list(head, l, title, null)); return; }
            LinearLayout c = col(head); c.setPadding(0, 0, 0, Ui.dp(20));
            JSONArray secs = d.optJSONArray("sections");
            for (int i = 0; secs != null && i < secs.length(); i++) {
                JSONObject s = secs.optJSONObject(i); List<Track> items = Track.list(s.optJSONArray("items"), "yt"); if (items.isEmpty()) continue;
                LinearLayout sec = Ui.col(); sec.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
                sec.addView(sectionTitle(s.optString("title")));
                if ("cards".equals(s.optString("layout"))) sec.addView(cards(items, s.optString("title"))); else for (int k = 0; k < items.size(); k++) sec.addView(trackRow(items.get(k), items, k, s.optString("title"), null));
                c.addView(sec);
            }
            if (secs == null || secs.length() == 0) c.addView(note("Здесь пока пусто"));
            box.addView(scroll(c));
        }, "href", href);
    }
    JSONObject findPlaylist(String id) { JSONArray a = jarr("playlists"); for (int i = 0; i < a.length(); i++) if (id.equals(a.optJSONObject(i).optString("id"))) return a.optJSONObject(i); return null; }
    FrameLayout plBox; String plOpen;
    void openPlaylist(String id) { plBox = new FrameLayout(this); plOpen = id; push(plBox); paintPlaylist(); }
    void paintPlaylist() {
        if (plBox == null || plOpen == null) return;
        final JSONObject p = findPlaylist(plOpen); if (p == null) return;
        final List<Track> l = new ArrayList<>(); for (Track t : Track.list(p.optJSONArray("items"), "yt")) if (!isDisliked(t)) l.add(t);
        final String name = p.optString("name");
        View head = hero(firstArt(p.optJSONArray("items")), "library", 0xFF4B4B4B, "Плейлист YouPlay • " + l.size() + " тр.", name, "YouTube, SoundCloud и файлы вместе",
            () -> playList(l, 0, name), () -> { List<Track> s = new ArrayList<>(l); Collections.shuffle(s); playList(s, 0, name); }, "dots", () -> playlistMenu(p));
        plBox.removeAllViews();
        plBox.addView(l.isEmpty() ? scroll(col(head, note("Пока пусто. Нажмите ⋯ у любого трека → «Добавить в плейлист»."))) : list(head, l, name, p));
    }
    void openScSet(final String url, final String title, final String art) {
        final FrameLayout box = new FrameLayout(this); box.addView(scroll(col(hero(art, "cloud", 0xFF4B4B4B, "SoundCloud", title, "Загружаю…", null, null, null, null), loading())));
        push(box);
        engine.sc("set", url, d -> {
            final List<Track> l = new ArrayList<>(); for (Track t : Track.list(d.optJSONArray("items"), "sc")) { t.src = "sc"; if (!isDisliked(t)) l.add(t); }
            View head = hero(art, "cloud", 0xFF4B4B4B, "SoundCloud • " + l.size() + " тр.", title, null, l.isEmpty() ? null : (Runnable) () -> playList(l, 0, title), () -> { List<Track> s = new ArrayList<>(l); Collections.shuffle(s); playList(s, 0, title); }, null, null);
            box.removeAllViews();
            box.addView(l.isEmpty() ? scroll(col(head, note("Не удалось открыть плейлист SoundCloud"))) : list(head, l, title, null));
        });
    }

    // ═════════ sheets: track menu, playlists ═════════
    Dialog sheet(View body) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout c = Ui.col(); c.setPadding(Ui.dp(18), Ui.dp(10), Ui.dp(18), Ui.dp(18) + insetBottom);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(Ui.SURF); float r = Ui.dp(Math.max(14, Ui.RC * 2)); bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); c.setBackground(bg);
        View grab = new View(this); grab.setBackground(Ui.round(Ui.S3, 3)); LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Ui.dp(38), Ui.dp(5)); gl.gravity = Gravity.CENTER_HORIZONTAL; gl.bottomMargin = Ui.dp(14); c.addView(grab, gl);
        c.addView(body);
        d.setContentView(c);
        Window w = d.getWindow();
        if (w != null) { w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT)); w.setLayout(Ui.MATCH, Ui.WRAP); w.setGravity(Gravity.BOTTOM); w.setDimAmount(0.6f); w.setWindowAnimations(android.R.style.Animation_InputMethod); w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
        d.show();
        return d;
    }
    View menuItem(String icon, String label, Runnable r) {
        LinearLayout b = Ui.row(Gravity.CENTER_VERTICAL); b.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        b.setBackground(Ui.ripple(Ui.round(Color.TRANSPARENT, 12), true));
        b.addView(Ui.icon(icon, 24, Ui.MUTED));
        TextView t = Ui.line(label, 15.5f, Ui.TEXT, false); t.setPadding(Ui.dp(18), 0, 0, 0); b.addView(t, Ui.lpw(1));
        b.setLayoutParams(new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(52)));
        Ui.clickable(b, r);
        return b;
    }
    View sheetHead(Track t) {
        LinearLayout h = Ui.row(Gravity.CENTER_VERTICAL); h.setPadding(0, 0, 0, Ui.dp(12));
        ImageView cv = Ui.cover(54, Ui.RCOVER); Ui.load(cv, t.art, Ui.dp(54) * 2); h.addView(cv);
        LinearLayout m = Ui.col(); m.setPadding(Ui.dp(14), 0, 0, 0);
        m.addView(Ui.line(t.title, 16, Ui.TEXT, true));
        LinearLayout s = Ui.row(Gravity.CENTER_VERTICAL); s.setPadding(0, Ui.dp(5), 0, 0); s.addView(Ui.badge(t.src)); TextView a = Ui.line(t.artist, 13, Ui.MUTED, false); a.setPadding(Ui.dp(7), 0, 0, 0); s.addView(a); m.addView(s);
        h.addView(m, Ui.lpw(1));
        return h;
    }
    void trackMenu(final Track t, final JSONObject pl) {
        LinearLayout c = Ui.col();
        c.addView(sheetHead(t));
        final Dialog[] d = new Dialog[1];
        c.addView(menuItem("play", "Играть сейчас", () -> { d[0].dismiss(); List<Track> l = new ArrayList<>(); l.add(t); playList(l, 0, t.title); }));
        c.addView(menuItem("queue", "Играть следующим", () -> { d[0].dismiss(); P.addNext(t); toast("Будет играть следующим"); paintUpNext(); }));
        c.addView(menuItem("plus", "Добавить в плейлист…", () -> { d[0].dismiss(); addToPlaylist(t); }));
        if (pl != null) c.addView(menuItem("close", "Убрать из «" + pl.optString("name") + "»", () -> { d[0].dismiss(); removeFromPlaylist(pl, t); }));
        if (!"local".equals(t.src)) { final boolean liked = likedTrack(t); c.addView(menuItem(liked ? "heart" : "heartLine", liked ? "Убрать из любимого" : "В любимое", () -> { d[0].dismiss(); likeTrack(t); })); }
        if (!"local".equals(t.src)) c.addView(menuItem("share", "Поделиться", () -> { d[0].dismiss(); share(t); }));
        c.addView(menuItem("broken", "Не предлагать этот трек", () -> { d[0].dismiss(); dislike(t); }));
        d[0] = sheet(c);
    }
    void playlistMenu(final JSONObject p) {
        LinearLayout c = Ui.col(); final Dialog[] d = new Dialog[1];
        c.addView(menuItem("lyrics", "Переименовать", () -> { d[0].dismiss(); askText("Название плейлиста", p.optString("name"), v -> { try { p.put("name", v); } catch (Exception ignored) {} savePlaylist(p); paintPlaylist(); paintLib(); }); }));
        c.addView(menuItem("close", "Удалить плейлист", () -> { d[0].dismiss(); new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Удалить «" + p.optString("name") + "»?").setMessage("Треки останутся в YouTube Music и SoundCloud.").setNegativeButton("Отмена", null).setPositiveButton("Удалить", (x, y) -> { deletePlaylist(p.optString("id")); plOpen = null; onBackPressed(); toast("Плейлист удалён"); }).show(); }));
        d[0] = sheet(c);
    }
    interface Str { void on(String s); }
    void askText(String title, String value, final Str done) {
        LinearLayout c = Ui.col();
        c.addView(Ui.text(title, 20, Ui.TEXT, true));
        final EditText e = field(value);
        c.addView(e);
        final Dialog[] d = new Dialog[1];
        LinearLayout r = Ui.row(Gravity.END); r.addView(Ui.pill("Сохранить", true, () -> { String v = e.getText().toString().trim(); if (v.isEmpty()) return; d[0].dismiss(); done.on(v); })); c.addView(r);
        d[0] = sheet(c);
        e.requestFocus(); Ui.main.postDelayed(() -> showKeyboard(e), 150);
    }
    EditText field(String value) {
        EditText e = new EditText(this); e.setText(value == null ? "" : value); e.setSingleLine(true); e.setTextColor(Ui.TEXT); e.setHintTextColor(Ui.FAINT); e.setTextSize(16);
        e.setBackground(Ui.card(Ui.RC + 4)); e.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(52)); lp.topMargin = Ui.dp(14); lp.bottomMargin = Ui.dp(14); e.setLayoutParams(lp);
        return e;
    }
    View pick(String art, String icon, int iconColor, String title, String sub, boolean check, Runnable r) {
        LinearLayout b = Ui.row(Gravity.CENTER_VERTICAL); b.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        b.setBackground(Ui.ripple(Ui.card(Ui.RC + 4), true));
        FrameLayout pc = new FrameLayout(this); pc.setBackground(Ui.round(Ui.S3, Ui.RCOVER)); Ui.clip(pc, Ui.RCOVER);
        if (art != null && !art.isEmpty()) { ImageView img = Ui.cover(0, Ui.RCOVER); pc.addView(img, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)); Ui.load(img, art, Ui.dp(88)); }
        else pc.addView(Ui.icon(icon, 22, iconColor), new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
        b.addView(pc, new LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(46)));
        LinearLayout m = Ui.col(); m.setPadding(Ui.dp(12), 0, 0, 0);
        m.addView(Ui.line(title, 15, Ui.TEXT, true)); TextView s = Ui.text(sub, 12.5f, Ui.MUTED, false); s.setPadding(0, Ui.dp(3), 0, 0); m.addView(s);
        b.addView(m, Ui.lpw(1));
        if (check) b.addView(Ui.icon("check", 20, Ui.ACCENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); lp.bottomMargin = Ui.dp(8); b.setLayoutParams(lp);
        if (r != null) Ui.clickable(b, r);
        return b;
    }
    void addToPlaylist(final Track t) {
        final LinearLayout c = Ui.col();
        c.addView(Ui.text("В плейлист", 20, Ui.TEXT, true));
        TextView hint = Ui.text("«" + t.title + "» · " + ("yt".equals(t.src) ? "плейлисты YouPlay и YouTube Music" : "sc".equals(t.src) ? "плейлисты YouPlay и SoundCloud" : "плейлисты YouPlay"), 13, Ui.MUTED, false);
        hint.setPadding(0, Ui.dp(6), 0, Ui.dp(14)); c.addView(hint);
        final LinearLayout list = Ui.col();
        c.addView(scroll(list), new LinearLayout.LayoutParams(Ui.MATCH, Math.min(Ui.dp(420), getResources().getDisplayMetrics().heightPixels / 2)));
        final Dialog d = sheet(c);
        final Runnable draw = () -> {
            list.removeAllViews();
            list.addView(pick(null, "plus", Ui.ACCENT, "Новый плейлист", "Создать и добавить трек", false, () -> { d.dismiss(); createPlaylist(t); }));
            JSONArray pls = jarr("playlists");
            for (int i = 0; i < pls.length(); i++) {
                final JSONObject p = pls.optJSONObject(i); final boolean has = plHas(p, t);
                list.addView(pick(firstArt(p.optJSONArray("items")), "library", Ui.ACCENT, p.optString("name"), "YouPlay · " + p.optJSONArray("items").length() + " тр.", has, () -> { d.dismiss(); if (has) toast("Уже есть в «" + p.optString("name") + "»"); else { addTo(p, t); toast("Добавлено в «" + p.optString("name") + "»"); } }));
            }
            if ("yt".equals(t.src) && plYt != null && plYt.optJSONArray("items") != null) {
                JSONArray a = plYt.optJSONArray("items");
                for (int i = 0; i < a.length(); i++) { final JSONObject p = a.optJSONObject(i); list.addView(pick(p.optString("art"), "yt", Ui.YT, p.optString("title"), "YouTube Music", false, () -> { d.dismiss(); toast("Добавляю в YouTube Music…"); engine.eng("plAdd", r -> toast(r.optBoolean("ok") ? "✓ Добавлено в «" + p.optString("title") + "»" : r.has("login") ? "Войдите в YouTube Music" : "YouTube Music не принял трек"), "videoId", t.videoId, "title", t.title, "artist", t.artist, "playlist", p.optString("title")); })); }
            }
            if ("sc".equals(t.src) && plSc != null && plSc.optJSONArray("items") != null) {
                JSONArray a = plSc.optJSONArray("items");
                for (int i = 0; i < a.length(); i++) { final JSONObject p = a.optJSONObject(i); if (!p.optBoolean("mine", true)) continue; list.addView(pick(p.optString("art"), "cloud", Ui.SC, p.optString("title"), "SoundCloud · " + p.optInt("count") + " тр.", false, () -> { d.dismiss(); toast("Добавляю в SoundCloud…"); engine.sc("addto", t.url + "#name=" + enc(p.optString("title")), r -> toast(r.optBoolean("ok") ? "✓ Добавлено в «" + p.optString("title") + "»" : "SoundCloud не принял трек")); })); }
            }
            if (plBusy) list.addView(note("Загружаю плейлисты из аккаунтов…"));
        };
        draw.run();
        if (!"local".equals(t.src)) loadRemotePlaylists(false, () -> { if (d.isShowing()) draw.run(); });
    }
    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; } }
    void createPlaylist(final Track t) {
        final boolean ytIn = account.optBoolean("signedIn");
        final boolean ytOk = ytIn && (t == null || "yt".equals(t.src)), scOk = scLogin && t != null && "sc".equals(t.src);
        LinearLayout c = Ui.col();
        c.addView(Ui.text("Новый плейлист", 20, Ui.TEXT, true));
        final EditText e = field(""); e.setHint("Название плейлиста"); c.addView(e);
        final String[] where = {"yp"};
        final List<View> opts = new ArrayList<>();
        String[][] ws = {{"yp", "library", "YouPlay", "Любые треки вместе: YouTube, SoundCloud и файлы"},
            {"yt", "yt", "YouTube Music", ytOk ? "Сохранится в вашем аккаунте YouTube Music" : !ytIn ? "Войдите в YouTube Music в настройках" : "Сюда можно только треки YouTube"},
            {"sc", "cloud", "SoundCloud", scOk ? "Сохранится в вашем аккаунте SoundCloud" : !scLogin ? "Подключите SoundCloud в настройках" : t == null ? "SoundCloud создаёт плейлист с первым треком — нажмите ⋯ у трека" : "Сюда можно только треки SoundCloud"}};
        for (final String[] w : ws) {
            final boolean enabled = "yp".equals(w[0]) || ("yt".equals(w[0]) && ytOk) || ("sc".equals(w[0]) && scOk);
            final View v = pick(null, w[1], "yt".equals(w[1]) ? Ui.YT : "cloud".equals(w[1]) ? Ui.SC : Ui.ACCENT, w[2], w[3], false, null);
            v.setAlpha(enabled ? 1f : 0.45f);
            opts.add(v); c.addView(v);
            v.setOnClickListener(x -> { if (!enabled) return; where[0] = w[0]; for (View o : opts) { GradientDrawable g = Ui.round(Ui.S2, Ui.RC + 4); if (o == v) g.setStroke(Ui.dp(2), Ui.ACCENT); o.setBackground(g); } });
        }
        GradientDrawable g0 = Ui.round(Ui.S2, Ui.RC + 4); g0.setStroke(Ui.dp(2), Ui.ACCENT); opts.get(0).setBackground(g0);
        final Dialog[] d = new Dialog[1];
        LinearLayout r = Ui.row(Gravity.END); r.setPadding(0, Ui.dp(6), 0, 0);
        r.addView(Ui.pill("Создать", true, () -> {
            final String name = e.getText().toString().trim(); if (name.isEmpty()) { e.requestFocus(); return; }
            d[0].dismiss();
            if ("yp".equals(where[0])) {
                JSONObject p = new JSONObject(); JSONArray items = new JSONArray(); if (t != null) items.put(t.json());
                try { p.put("id", "p" + Long.toString(System.currentTimeMillis(), 36)); p.put("name", name); p.put("items", items); } catch (Exception ignored) {}
                JSONArray all = jarr("playlists"); JSONArray n = new JSONArray(); n.put(p); for (int i = 0; i < all.length(); i++) n.put(all.optJSONObject(i));
                prefs.edit().putString("playlists", n.toString()).apply();
                toast("Плейлист «" + name + "» создан"); paintLib();
            } else if ("yt".equals(where[0])) {
                toast("Создаю плейлист в YouTube Music…");
                Engine.Cb cb = res -> { plAt = 0; toast(res.optBoolean("ok") ? "✓ «" + name + "» создан в YouTube Music" : "YouTube Music не создал плейлист"); loadRemotePlaylists(true, this::paintLib); };
                if (t != null) engine.eng("plCreate", cb, "name", name, "videoId", t.videoId, "title", t.title, "artist", t.artist); else engine.eng("plCreate", cb, "name", name);
            } else {
                toast("Создаю плейлист в SoundCloud…");
                engine.sc("create", t.url + "#name=" + enc(name), res -> { plAt = 0; toast(res.optBoolean("ok") ? "✓ «" + name + "» создан в SoundCloud" : "SoundCloud не создал плейлист"); loadRemotePlaylists(true, this::paintLib); });
            }
        }));
        c.addView(r);
        d[0] = sheet(c);
        e.requestFocus(); Ui.main.postDelayed(() -> showKeyboard(e), 150);
    }
    boolean plHas(JSONObject p, Track t) { JSONArray a = p.optJSONArray("items"); for (int i = 0; a != null && i < a.length(); i++) if (Track.from(a.optJSONObject(i), "yt").key().equals(t.key())) return true; return false; }
    void addTo(JSONObject p, Track t) { try { p.optJSONArray("items").put(t.json()); } catch (Exception ignored) {} savePlaylist(p); paintLib(); }
    void removeFromPlaylist(JSONObject p, Track t) {
        JSONArray a = p.optJSONArray("items"), n = new JSONArray();
        for (int i = 0; a != null && i < a.length(); i++) if (!Track.from(a.optJSONObject(i), "yt").key().equals(t.key())) n.put(a.optJSONObject(i));
        try { p.put("items", n); } catch (Exception ignored) {}
        savePlaylist(p); paintPlaylist(); paintLib(); toast("Убрано из плейлиста");
    }
    void savePlaylist(JSONObject p) {
        JSONArray a = jarr("playlists");
        for (int i = 0; i < a.length(); i++) if (p.optString("id").equals(a.optJSONObject(i).optString("id"))) { try { a.put(i, p); } catch (Exception ignored) {} }
        prefs.edit().putString("playlists", a.toString()).apply();
    }
    void deletePlaylist(String id) { JSONArray a = jarr("playlists"), n = new JSONArray(); for (int i = 0; i < a.length(); i++) if (!id.equals(a.optJSONObject(i).optString("id"))) n.put(a.optJSONObject(i)); prefs.edit().putString("playlists", n.toString()).apply(); paintLib(); }
    JSONArray jarr(String k) { try { return new JSONArray(prefs.getString(k, "[]")); } catch (Exception e) { return new JSONArray(); } }

    // ═════════ background: battery optimisation stops music with the screen off on many phones ═════════
    boolean backgroundAllowed() { try { return ((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()); } catch (Exception e) { return true; } }
    void askBattery(boolean now) {
        if (backgroundAllowed()) { if (now) toast("Уже разрешено"); return; }
        Runnable open = () -> {
            try { startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) { try { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Exception ignored) { toast("Откройте настройки батареи и разрешите YouPlay работать в фоне"); } }
        };
        if (now) { open.run(); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Музыка при выключенном экране")
            .setMessage("Чтобы телефон не останавливал музыку, когда гаснет экран, разрешите YouPlay работать без ограничений батареи. Это можно сделать и позже в настройках YouPlay.")
            .setNegativeButton("Позже", null).setPositiveButton("Разрешить", (x, y) -> open.run()).show();
    }

    // ═════════ likes / dislikes / share / links ═════════
    // Likes work without any account: the heart always keeps the track in YouPlay's own list («myLikes»);
    // when you are signed in to YouTube Music / SoundCloud the like is also sent there.
    JSONArray myLikes() { return jarr("myLikes"); }
    boolean myLiked(Track t) { JSONArray a = myLikes(); String k = t.key(); for (int i = 0; i < a.length(); i++) if (k.equals(Track.from(a.optJSONObject(i), "yt").key())) return true; return false; }
    void setMyLike(Track t, boolean on) {
        JSONArray a = myLikes(), n = new JSONArray(); String k = t.key();
        if (on) { JSONObject o = t.json(); try { o.put("likedAt", java.time.Instant.now().toString()); } catch (Exception ignored) {} n.put(o); }
        for (int i = 0; i < a.length(); i++) if (!k.equals(Track.from(a.optJSONObject(i), "yt").key())) n.put(a.optJSONObject(i));
        prefs.edit().putString("myLikes", n.toString()).apply();
    }
    void like() { if (P.cur != null) likeTrack(P.cur); }
    void likeTrack(Track t) {
        if ("local".equals(t.src)) { JSONArray f = jarr("localFav"); JSONArray n = new JSONArray(); boolean had = false; for (int i = 0; i < f.length(); i++) { if (t.id.equals(f.optString(i))) had = true; else n.put(f.optString(i)); } if (!had) n.put(t.id); prefs.edit().putString("localFav", n.toString()).apply(); toast(had ? "Убрано из любимого" : "♥ В любимом"); paintNP(); onState(); return; }
        boolean on = !likedTrack(t);
        setMyLike(t, on);
        if ("yt".equals(t.src)) {
            boolean signed = account.optBoolean("signedIn"), playingNow = P.cur != null && t.key().equals(P.cur.key());
            if (signed && playingNow && t.liked != on) { engine.control("like"); t.liked = on; prefs.edit().remove("likes").apply(); }
            toast(on ? (signed ? "♥ В любимом и в YouTube Music" : "♥ В любимом") : "Убрано из любимого");
        } else if ("sc".equals(t.src)) {
            if (scLogin && scLiked(t.url) != on) likeSc(t);
            else toast(on ? "♥ В любимом" : "Убрано из любимого");
        }
        paintNP(); onState();
    }
    boolean likedNow() { return P.cur != null && likedTrack(P.cur); }
    boolean likedTrack(Track t) {
        if ("local".equals(t.src)) { JSONArray f = jarr("localFav"); for (int i = 0; i < f.length(); i++) if (t.id.equals(f.optString(i))) return true; return false; }
        if (myLiked(t)) return true;
        if ("sc".equals(t.src)) return scLiked(t.url);
        if (t.liked) return true;
        JSONObject lc = cached("likes"); JSONArray a = lc == null ? null : lc.optJSONArray("yt");
        for (int i = 0; a != null && i < a.length(); i++) if (t.videoId != null && t.videoId.equals(a.optJSONObject(i).optString("videoId"))) return true;
        return false;
    }
    void likeSc(final Track t) {
        final boolean liked = scLiked(t.url);
        toast(liked ? "Убираю лайк…" : "Ставлю лайк в SoundCloud…");
        engine.sc(liked ? "unlike" : "like", t.url, r -> {
            if (r.has("login") && !r.optBoolean("login")) { toast("Войдите в SoundCloud в настройках"); return; }
            if (!r.optBoolean("ok")) { toast("SoundCloud не принял лайк"); return; }
            JSONObject lc = cached("likes"); if (lc == null) lc = new JSONObject();
            JSONArray a = lc.optJSONArray("sc"), n = new JSONArray();
            if (!liked) { JSONObject o = t.json(); try { o.put("likedAt", java.time.Instant.now().toString()); } catch (Exception ignored) {} n.put(o); }
            for (int i = 0; a != null && i < a.length(); i++) if (!t.url.equals(a.optJSONObject(i).optString("url"))) n.put(a.optJSONObject(i));
            try { lc.put("sc", n); } catch (Exception ignored) {}
            prefs.edit().putString("likes", lc.toString()).apply();
            toast(liked ? "Убрано из лайков SoundCloud" : "♥ Сохранено в SoundCloud"); paintNP(); onState();
        });
    }
    boolean isDisliked(Track t) { JSONArray a = jarr("disliked"); String k = t.key(); for (int i = 0; i < a.length(); i++) if (k.equals(a.optJSONObject(i).optString("key"))) return true; return false; }
    void dislike(Track t) {
        if (t == null) return;
        JSONArray a = jarr("disliked");
        if (isDisliked(t)) { JSONArray n = new JSONArray(); for (int i = 0; i < a.length(); i++) if (!t.key().equals(a.optJSONObject(i).optString("key"))) n.put(a.optJSONObject(i)); prefs.edit().putString("disliked", n.toString()).apply(); toast("Снова можно предлагать"); paintNP(); return; }
        JSONObject o = t.json(); try { o.put("key", t.key()); } catch (Exception ignored) {}
        JSONArray n = new JSONArray(); n.put(o); for (int i = 0; i < a.length(); i++) n.put(a.optJSONObject(i));
        prefs.edit().putString("disliked", n.toString()).apply();
        boolean isCur = P.cur != null && P.cur.key().equals(t.key());
        if (isCur && "yt".equals(t.src)) engine.control("dislike");
        toast("Больше не предложу: " + t.title);
        if (isCur) P.next(false);
    }
    /** Share a track: a YouPlay link (opens right in YouPlay) plus the ordinary web link. */
    void share(Track t) {
        if (t == null) return;
        String web = "yt".equals(t.src) ? "https://music.youtube.com/watch?v=" + t.videoId : "sc".equals(t.src) ? t.url : null;
        if (web == null) { toast("Файлом с телефона поделиться нельзя"); return; }
        String yp = "yt".equals(t.src) ? "youplay://yt/" + t.videoId : "youplay://sc/" + Uri.encode(web);
        String text = "🎵 " + t.title + (t.artist.isEmpty() ? "" : " — " + t.artist) + "\nОткрыть в YouPlay: " + yp + "\n(или вставьте эту ссылку в поиск YouPlay)\n" + web;
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Поделиться треком"));
    }
    static Track trackFromLink(String s) {
        if (s == null) return null;
        s = s.trim();
        Matcher m = Pattern.compile("youplay://(yt|sc)/([^\\s]+)", Pattern.CASE_INSENSITIVE).matcher(s);
        if (m.find()) {
            String v = Uri.decode(m.group(2).replaceAll("/+$", ""));
            Track t = new Track(); if ("yt".equalsIgnoreCase(m.group(1))) { t.src = "yt"; t.videoId = v; } else { t.src = "sc"; t.url = v; }
            return t;
        }
        m = Pattern.compile("(?:music\\.youtube\\.com|youtube\\.com|m\\.youtube\\.com)/watch\\?[^\\s]*?v=([\\w-]{6,})|youtu\\.be/([\\w-]{6,})").matcher(s);
        if (m.find()) { Track t = new Track(); t.src = "yt"; t.videoId = m.group(1) != null ? m.group(1) : m.group(2); return t; }
        m = Pattern.compile("https?://(?:www\\.|m\\.)?soundcloud\\.com/[^\\s?#]+").matcher(s);
        if (m.find()) { Track t = new Track(); t.src = "sc"; t.url = m.group().replace("://m.", "://").replace("://www.", "://"); return t; }
        return null;
    }
    boolean openLink(String s) {
        final Track t = trackFromLink(s);
        if (t == null) return false;
        toast("Открываю трек по ссылке…");
        List<Track> l = new ArrayList<>(); l.add(t);
        P.playList(l, 0, "По ссылке");
        openNP();
        return true;
    }
    void handleIntent(Intent i) {
        if (i == null) return;
        String s = i.getDataString();
        if (s == null && Intent.ACTION_SEND.equals(i.getAction())) s = i.getStringExtra(Intent.EXTRA_TEXT);
        if (s == null) return;
        final String link = s;
        i.setData(null); i.removeExtra(Intent.EXTRA_TEXT);
        Ui.main.postDelayed(() -> { if (!openLink(link)) toast("Не понял ссылку"); }, engineReady ? 100 : 1500);
    }

    // ═════════ Настройки ═════════
    View settingsScreen() {
        LinearLayout c = page();
        c.addView(header("Настройки", null));
        c.addView(setTitle("Оформление"));
        LinearLayout themes = Ui.row(Gravity.TOP);
        for (final String[] th : Ui.THEMES) {
            boolean on = th[0].equals(Ui.THEME);
            LinearLayout card = Ui.col(); card.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), Ui.dp(12));
            String id = th[0];
            GradientDrawable cb = "glass".equals(id) ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF5B3F7A, 0xFF2B2F45, 0xFF101320})
                : "aero".equals(id) ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF2E7DB8, 0xFF16466E, 0xFF0A2440}) : new GradientDrawable();
            if (!"glass".equals(id) && !"aero".equals(id)) cb.setColor(Ui.previewBg(id));
            cb.setCornerRadius(Ui.dp(14)); cb.setStroke(Ui.dp(on ? 2 : 1), on ? Ui.ACCENT : 0x33FFFFFF); card.setBackground(Ui.ripple(cb, true));
            // a tiny picture of the theme: a cover, two lines and a play button in its colours and shapes
            int acc = id.equals(Ui.THEME) ? Ui.ACCENT : Ui.defaultAccent(id);
            FrameLayout pv = new FrameLayout(this);
            View cov = new View(this);
            if ("glass".equals(id)) { GradientDrawable gg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x55FFFFFF, 0x1AFFFFFF}); gg.setCornerRadius(Ui.dp(14)); gg.setStroke(Ui.dp(1), 0x66FFFFFF); cov.setBackground(gg); }
            else if ("aero".equals(id)) { GradientDrawable gg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x88FFFFFF, 0x22FFFFFF}); gg.setCornerRadius(Ui.dp(4)); gg.setStroke(Ui.dp(1), 0xAAFFFFFF); cov.setBackground(gg); }
            else cov.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{acc, Ui.shade(acc, 0.25f, 0.3f, 1f)}));
            Ui.clip(cov, "spotify".equals(id) ? 3 : "classic".equals(id) ? 10 : "glass".equals(id) ? 14 : "holo".equals(id) ? 0 : "aero".equals(id) ? 4 : 6);
            pv.addView(cov, new FrameLayout.LayoutParams(Ui.dp(116), Ui.dp(64)));
            if ("holo".equals(id)) { View hl = new View(this); hl.setBackgroundColor(acc); pv.addView(hl, new FrameLayout.LayoutParams(Ui.dp(40), Ui.dp(3))); }
            View dot = new View(this);
            if ("aero".equals(id)) { GradientDrawable o = oval(0xFF2A8BE0); o.setStroke(Ui.dp(1), Color.WHITE); dot.setBackground(o); } else dot.setBackground(oval(acc));
            FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(20), Ui.dp(20), Gravity.BOTTOM | Gravity.END); pv.addView(dot, dl);
            View l1 = new View(this); l1.setBackground(Ui.round(0xCCFFFFFF, 2)); FrameLayout.LayoutParams p1 = new FrameLayout.LayoutParams(Ui.dp(70), Ui.dp(6), Gravity.BOTTOM); p1.bottomMargin = Ui.dp(12); pv.addView(l1, p1);
            View l2 = new View(this); l2.setBackground(Ui.round(0x66FFFFFF, 2)); FrameLayout.LayoutParams p2 = new FrameLayout.LayoutParams(Ui.dp(46), Ui.dp(5), Gravity.BOTTOM); p2.bottomMargin = Ui.dp(2); pv.addView(l2, p2);
            card.addView(pv, new LinearLayout.LayoutParams(Ui.dp(116), Ui.dp(96)));
            TextView n = Ui.line(th[1], 14, Color.WHITE, true); n.setPadding(0, Ui.dp(10), 0, 0); card.addView(n);
            TextView dsc = Ui.lines(th[2], 11.5f, 0xFFAAAAAA, false, 3); dsc.setPadding(0, Ui.dp(4), 0, 0); card.addView(dsc, new LinearLayout.LayoutParams(Ui.dp(116), Ui.WRAP));
            Ui.clickable(card, () -> { if (th[0].equals(Ui.THEME)) return; prefs.edit().putString("theme", th[0]).apply(); Ui.theme(th[0], prefs.getInt("accent." + th[0], 0)); buildUi(); toast("Тема: " + th[1]); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP); lp.rightMargin = Ui.dp(10);
            themes.addView(card, lp);
        }
        HorizontalScrollView ths = new HorizontalScrollView(this); ths.setHorizontalScrollBarEnabled(false); ths.addView(themes); c.addView(ths);
        TextView ah = Ui.text("Цвет акцента", 14, Ui.TEXT, true); ah.setPadding(Ui.dp(4), Ui.dp(18), 0, Ui.dp(10)); c.addView(ah);
        LinearLayout acc = Ui.row(Gravity.CENTER_VERTICAL);
        int[] colors = {Ui.defaultAccent(Ui.THEME), 0xFF1ED760, 0xFFFF5A36, 0xFFFF3D6E, 0xFFFFB020, 0xFF22B8E6, 0xFF4A7DFF, 0xFF9B6BFF, 0xFFE6E1DC};
        List<Integer> seen = new ArrayList<>();
        for (final int col : colors) {
            if (seen.contains(col)) continue; seen.add(col);
            FrameLayout b = new FrameLayout(this); GradientDrawable g = oval(col);
            if (col == Ui.ACCENT) g.setStroke(Ui.dp(3), Ui.TEXT);
            b.setBackground(g);
            if (col == Ui.ACCENT) b.addView(Ui.icon("check", 18, Ui.lum(col) > 150 ? Color.BLACK : Color.WHITE), new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.CENTER));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(38), Ui.dp(38)); lp.rightMargin = Ui.dp(10);
            Ui.clickable(b, () -> { prefs.edit().putInt("accent." + Ui.THEME, col).apply(); Ui.ACCENT = col; buildUi(); });
            acc.addView(b, lp);
        }
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(acc); c.addView(hs);
        c.addView(setTitle("Аккаунты"));
        boolean yIn = account.optBoolean("signedIn");
        c.addView(accRow("yt", Ui.YT, "YouTube Music", !engineReady ? "Подключаюсь…" : yIn ? "✓ Вход выполнен" : "Вход не выполнен", yIn ? "Сменить" : "Войти", this::googleLogin));
        c.addView(accRow("cloud", Ui.SC, "SoundCloud", !scChecked ? "Проверяю…" : scLogin ? "✓ " + (scUser.isEmpty() ? "Подключён" : scUser) : "Вход не выполнен", scLogin ? "Выйти" : "Войти", () -> { if (scLogin) { scLogout(); scLogin = false; showTab("settings"); } else scLoginDialog(); }));
        if (!scChecked) engine.sc("status", "", d -> { scChecked = true; scLogin = d.optBoolean("login"); scUser = d.optString("user", ""); if ("settings".equals(tab) && stack.size() == 1) showTab("settings"); });
        c.addView(setTitle("Плеер"));
        c.addView(toggle("npLyrics", true, "Текст песни в плеере", "Карточка с текстом под кнопками; нажмите — откроется на весь экран", () -> { if (lyCard != null) lyCard.setVisibility(prefs.getBoolean("npLyrics", true) ? View.VISIBLE : View.GONE); }));
        c.addView(toggle("npNext", true, "«Далее в очереди» в плеере", "Следующие треки под текстом песни", () -> { if (nextCard != null) nextCard.setVisibility(prefs.getBoolean("npNext", true) ? View.VISIBLE : View.GONE); }));
        c.addView(toggle("autoNP", true, "Открывать плеер при запуске трека", "Сразу полный экран с обложкой и текстом", null));
        c.addView(setTitle("Воспроизведение"));
        final boolean bg = backgroundAllowed();
        c.addView(accRow("phone", bg ? Ui.LOCAL : Ui.MUTED, "Работа в фоне", bg ? "✓ Экономия батареи не мешает музыке" : "Экономия батареи может останавливать музыку при выключенном экране", bg ? null : "Разрешить", () -> askBattery(true)));
        c.addView(toggle("adblock", true, "Блокировка рекламы", "Реклама в YouTube Music не показывается и не звучит", () -> engine.adblock = prefs.getBoolean("adblock", true)));
        c.addView(setTitle("Текст песни"));
        c.addView(toggle("lyWords", true, "Подсветка по словам", "Слова загораются по мере пения, как в караоке; выключите — будет гореть вся строка", () -> lyLast = -2));
        c.addView(setTitle("Бета-функции"));
        TextView bn = Ui.text("Как на компьютере. Могут работать не на всех телефонах — если что-то не так, просто выключите.", 12.5f, Ui.MUTED, false); bn.setPadding(Ui.dp(4), 0, Ui.dp(4), Ui.dp(10)); c.addView(bn);
        boolean eqOn = prefs.getBoolean("eqOn", false);
        c.addView(accRow("eq", eqOn ? Ui.ACCENT : Ui.MUTED, "Эквалайзер", eqOn ? "Включён · " + prefs.getString("eqPreset", "Ровно") : "10 полос и пресеты, как на ПК", "Открыть", this::openEqualizer));
        c.addView(toggle("clipBg", false, "Видео на фоне плеера", "Клип трека беззвучно играет за обложкой, если он есть на YouTube. Расходует больше трафика и батареи", this::checkClip));
        c.addView(toggle("desktopLand", false, "Как на Windows при повороте", "Поверните телефон горизонтально — плеер откроется в две колонки с текстом справа, а меню станет боковым", this::applyOrientation));
        c.addView(setTitle("Не предлагать"));
        final int nd = jarr("disliked").length();
        c.addView(accRow("broken", Ui.MUTED, "Скрытые треки", nd == 0 ? "Пока нет" : nd + " тр. — YouPlay их пропускает", nd > 0 ? "Очистить" : null, () -> { prefs.edit().putString("disliked", "[]").apply(); showTab("settings"); toast("Список очищен"); }));
        c.addView(setTitle("Приложение"));
        updLine = Ui.text(updText(), 13.5f, Ui.MUTED, false);
        LinearLayout ur = Ui.row(Gravity.CENTER_VERTICAL); ur.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(12), Ui.dp(12)); ur.setBackground(Ui.card(Ui.RC + 4));
        LinearLayout ut = Ui.col(); ut.addView(Ui.text("YouPlay " + BuildConfig.VERSION, 15, Ui.TEXT, true)); updLine.setPadding(0, Ui.dp(4), 0, 0); ut.addView(updLine);
        ur.addView(ut, Ui.lpw(1));
        ur.addView(Ui.pill("Проверить", false, () -> { updState = "checking"; paintUpd(); Ui.pool.execute(this::checkUpdate); }));
        c.addView(ur);
        return scroll(c);
    }
    View setTitle(String s) { return themedTitle(s, 19, Ui.dp(26)); }
    View accRow(String icon, int iconColor, String title, String sub, String btn, Runnable r) {
        LinearLayout b = Ui.row(Gravity.CENTER_VERTICAL); b.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(12), Ui.dp(12)); b.setBackground(Ui.card(Ui.RC + 4));
        b.addView(Ui.icon(icon, 26, iconColor));
        LinearLayout t = Ui.col(); t.setPadding(Ui.dp(14), 0, Ui.dp(8), 0);
        t.addView(Ui.text(title, 15, Ui.TEXT, true)); TextView s = Ui.text(sub, 13, sub.startsWith("✓") ? Ui.LOCAL : Ui.MUTED, false); s.setPadding(0, Ui.dp(4), 0, 0); t.addView(s);
        b.addView(t, Ui.lpw(1));
        if (btn != null) b.addView(Ui.pill(btn, !btn.equals("Выйти") && !btn.equals("Сменить") && !btn.equals("Очистить"), r));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); lp.bottomMargin = Ui.dp(8); b.setLayoutParams(lp);
        return b;
    }
    View toggle(final String key, boolean def, String title, String sub, final Runnable after) {
        final boolean[] on = {prefs.getBoolean(key, def)};
        LinearLayout b = Ui.row(Gravity.CENTER_VERTICAL); b.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12)); b.setBackground(Ui.ripple(Ui.card(Ui.RC + 4), true));
        LinearLayout t = Ui.col(); t.addView(Ui.text(title, 15, Ui.TEXT, true)); TextView s = Ui.text(sub, 12.5f, Ui.MUTED, false); s.setPadding(0, Ui.dp(4), 0, 0); t.addView(s);
        b.addView(t, Ui.lpw(1));
        final FrameLayout sw = new FrameLayout(this);
        final View knob = new View(this);
        final Runnable paint = () -> {
            sw.setBackground(Ui.round(on[0] ? Ui.ACCENT : Ui.S3, 14));
            knob.setBackground(oval(on[0] ? Ui.onAccent() : Color.WHITE));
            knob.animate().translationX(on[0] ? Ui.dp(20) : 0).setDuration(160).start();
        };
        FrameLayout.LayoutParams kl = new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER_VERTICAL); kl.leftMargin = Ui.dp(3);
        sw.addView(knob, kl); paint.run();
        LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(28)); swl.leftMargin = Ui.dp(10);
        b.addView(sw, swl);
        Ui.clickable(b, () -> { on[0] = !on[0]; prefs.edit().putBoolean(key, on[0]).apply(); paint.run(); if (after != null) after.run(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); lp.bottomMargin = Ui.dp(8); b.setLayoutParams(lp);
        return b;
    }

    // ═════════ sign-in ═════════
    void googleLogin() { loginDialog("https://accounts.google.com/ServiceLogin?service=youtube&continue=" + Uri.encode("https://www.youtube.com/signin?action_handle_signin=true&app=desktop&next=https%3A%2F%2Fmusic.youtube.com%2F"), "google"); }
    void scLoginDialog() { loginDialog("https://soundcloud.com/signin", "sc"); }
    /** A sign-in page: Google refuses embedded browsers ("; wv" in the user agent) and SoundCloud opens "Continue with Google" in a pop-up window. */
    static void loginSetup(WebView w) {
        Engine.setup(w); w.setBackgroundColor(Color.WHITE);
        WebSettings s = w.getSettings();
        s.setSupportMultipleWindows(true); s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replaceAll(" Version/\\d+(\\.\\d+)*", ""));
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
    }
    void loginDialog(String url, final String service) {
        final FrameLayout box = new FrameLayout(this); box.setBackgroundColor(Color.WHITE);
        final WebView w = new WebView(this);
        loginSetup(w);
        box.addView(w, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        final Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        d.setContentView(box);
        final boolean[] ok = {false};
        final List<WebView> pops = new ArrayList<>();
        final WebChromeClient chrome = new WebChromeClient() {
            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean user, android.os.Message msg) {
                final WebView pop = new WebView(MainActivity.this);
                loginSetup(pop);
                pop.setWebViewClient(new SafeClient());   // stays inside the pop-up, never an outside browser
                pop.setWebChromeClient(this);
                box.addView(pop, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH)); pops.add(pop);
                ((WebView.WebViewTransport) msg.obj).setWebView(pop); msg.sendToTarget();
                return true;
            }
            @Override public void onCloseWindow(WebView v) { pops.remove(v); box.removeView(v); v.destroy(); }
        };
        w.setWebChromeClient(chrome);
        final Runnable[] poll = new Runnable[1];
        final Runnable check = () -> {
            if (ok[0] || !d.isShowing()) return;
            if ("sc".equals(service)) { String ck = CookieManager.getInstance().getCookie("https://soundcloud.com"); if (ck != null && ck.contains("oauth_token=")) { ok[0] = true; d.dismiss(); } }
        };
        poll[0] = () -> { check.run(); if (!ok[0] && d.isShowing()) Ui.main.postDelayed(poll[0], 1000); };
        w.setWebViewClient(new SafeClient() {
            @Override public void onPageFinished(WebView v, String u) {
                if ("google".equals(service) && u.startsWith(Engine.YTM)) { ok[0] = true; d.dismiss(); }
                check.run();
            }
        });
        d.setOnKeyListener((dd, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_BACK || e.getAction() != android.view.KeyEvent.ACTION_UP) return code == android.view.KeyEvent.KEYCODE_BACK;
            if (!pops.isEmpty()) { WebView p = pops.get(pops.size() - 1); if (p.canGoBack()) p.goBack(); else chrome.onCloseWindow(p); }
            else if (w.canGoBack()) w.goBack(); else d.dismiss();
            return true;
        });
        d.setOnDismissListener(x -> {
            Ui.main.removeCallbacks(poll[0]);
            for (WebView p : new ArrayList<>(pops)) { box.removeView(p); p.destroy(); }
            CookieManager.getInstance().flush(); w.destroy();
            if (!ok[0]) { toast("Вход отменён"); return; }
            if ("google".equals(service)) { toast("Вы вошли в Google"); engineReady = false; engine.ready = false; engine.yt.loadUrl(Engine.YTM); prefs.edit().remove("likes").apply(); }
            else { toast("SoundCloud подключён"); scChecked = false; prefs.edit().remove("likes").apply(); }
            plAt = 0; if ("settings".equals(tab)) showTab("settings");
        });
        d.show();
        w.loadUrl(url);
        if ("sc".equals(service)) Ui.main.postDelayed(poll[0], 2000);
    }
    void scLogout() {
        CookieManager cm = CookieManager.getInstance();
        for (String host : new String[]{"https://soundcloud.com", "https://secure.soundcloud.com", "https://api-v2.soundcloud.com", "https://api-auth.soundcloud.com"}) {
            String all = cm.getCookie(host); if (all == null) continue;
            for (String part : all.split(";")) { String n = part.split("=")[0].trim(); if (n.isEmpty()) continue; cm.setCookie(host, n + "=; Max-Age=0; Path=/"); cm.setCookie(host, n + "=; Max-Age=0; Path=/; Domain=.soundcloud.com"); }
        }
        cm.flush();
        JSONObject lc = cached("likes"); if (lc != null) { try { lc.put("sc", new JSONArray()); } catch (Exception ignored) {} prefs.edit().putString("likes", lc.toString()).apply(); }
    }

    // ═════════ mini player ═════════
    ImageView miniArt; TextView miniTitle, miniArtist; FrameLayout miniPlay, miniLike, miniWrap, miniCard; View miniBar;
    void buildMini() {
        miniWrap = new FrameLayout(this);
        miniCard = new FrameLayout(this);
        LinearLayout mini = Ui.row(Gravity.CENTER_VERTICAL); mini.setPadding(Ui.dp(8), 0, Ui.dp(4), 0);
        miniArt = Ui.cover(42, Ui.RCOVER); mini.addView(miniArt);
        LinearLayout m = Ui.col(); m.setPadding(Ui.dp(10), 0, Ui.dp(6), 0);
        miniTitle = Ui.line("", 14, Ui.TEXT, true); miniArtist = Ui.line("", 12.5f, 0xCCFFFFFF, false); miniArtist.setPadding(0, Ui.dp(3), 0, 0);
        m.addView(miniTitle); m.addView(miniArtist);
        mini.addView(m, Ui.lpw(1));
        miniLike = Ui.iconButton("heartLine", 44, 24, Ui.TEXT, 0, this::like); mini.addView(miniLike);
        miniPlay = Ui.iconButton("play", 44, 28, Ui.TEXT, 0, () -> P.toggle()); mini.addView(miniPlay);
        miniCard.addView(mini, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        View track = new View(this); track.setBackgroundColor(0x33FFFFFF);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(2), Gravity.BOTTOM); tl.setMargins(Ui.dp(8), 0, Ui.dp(8), 0);
        miniCard.addView(track, tl);
        miniBar = new View(this); miniBar.setBackgroundColor(Ui.TEXT); miniBar.setPivotX(0); miniBar.setScaleX(0);
        miniCard.addView(miniBar, tl);
        Ui.clip(miniCard, Ui.RC + 2);
        Ui.clickable(miniCard, this::openNP);
        final float[] y0 = {-1};
        miniCard.setOnTouchListener((v, e) -> {   // swipe the mini player up to open the player
            if (e.getAction() == MotionEvent.ACTION_DOWN) y0[0] = e.getRawY();
            else if (e.getAction() == MotionEvent.ACTION_UP && y0[0] >= 0 && y0[0] - e.getRawY() > Ui.dp(40)) { y0[0] = -1; openNP(); return true; }
            return false;
        });
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(Ui.MATCH, Ui.dp(58)); int side = "float".equals(Ui.NAV_MODE) && sideBox == null ? Ui.dp(18) : Ui.dp(8); ml.setMargins(side, Ui.dp(2), side, Ui.dp(4));
        miniWrap.addView(miniCard, ml);
        miniWrap.setVisibility(P.cur == null ? View.GONE : View.VISIBLE);
        mainCol.addView(miniWrap, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(64)));
        paintColors();
    }
    void playList(List<Track> l, int i, String name) {
        if (l == null || l.isEmpty()) return;
        P.playList(l, i, name);
        if (prefs.getBoolean("autoNP", true)) openNP();
    }

    // ═════════ Now Playing ═════════
    boolean npOpen = false;
    /** The strip under the gesture bar: see-through over the player and the floating menu, the menu colour otherwise. */
    void navColor(boolean player) { getWindow().setNavigationBarColor(player || "float".equals(Ui.NAV_MODE) || land() ? Color.TRANSPARENT : "taskbar".equals(Ui.NAV_MODE) ? 0xFF0A1622 : Ui.NAV); }
    ImageView npBg, npArt; TextView npTitle, npArtist, npSrc, npCur, npDur, npBadge; FrameLayout npPlay, npLike, npDislike, npShuffle, npRepeat;
    SeekBar npSeek; boolean seeking = false; LinearLayout npTop, npPage, lyCard, nextCard, npNext, lyList, qBox, lyHead; View npShade, npEnd; ScrollView npScroll;
    FrameLayout lyFrame, lyFull, lyFullFrame; ListView qList; TextView lyFullTitle, lyFullArtist;
    void buildNowPlaying() {
        // swipe down anywhere on the player (while it is scrolled to the top) to close it
        npBox = new FrameLayout(this) {
            float x0, y0, ty0; boolean pull; final int slop = Ui.dp(14);
            boolean canPull() { return npScroll != null && npScroll.getScrollY() == 0 && lyFull.getVisibility() != View.VISIBLE && qBox.getVisibility() != View.VISIBLE && !seeking && !landscapeNP; }
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); pull = false; break;
                    case MotionEvent.ACTION_MOVE: { float dy = e.getRawY() - y0, dx = Math.abs(e.getRawX() - x0); if (canPull() && dy > slop && dy > dx * 1.4f) { pull = true; ty0 = dy; return true; } break; }
                }
                return false;
            }
            @Override public boolean onTouchEvent(MotionEvent e) {
                if (!pull) return super.onTouchEvent(e);
                float dy = e.getRawY() - y0 - ty0;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE: setTranslationY(Math.max(0, dy)); return true;
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                        pull = false;
                        if (getTranslationY() > Ui.dp(110)) closeNP(); else animate().translationY(0).setDuration(180).start();
                        return true;
                }
                return true;
            }
        };
        npBox.setBackgroundColor(Ui.BG); npBox.setClickable(true);
        npBg = new ImageView(this); npBg.setScaleType(ImageView.ScaleType.CENTER_CROP); npBg.setAlpha(0.6f);
        if (Build.VERSION.SDK_INT >= 31) npBg.setRenderEffect(RenderEffect.createBlurEffect(Ui.dp(70), Ui.dp(70), Shader.TileMode.CLAMP));
        npBg.setVisibility(Ui.BLUR_NP ? View.VISIBLE : View.GONE);
        npBox.addView(npBg, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        npShade = new View(this);
        npBox.addView(npShade, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        npScroll = new ScrollView(this); npScroll.setVerticalScrollBarEnabled(false); npScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout inner = Ui.col();
        npScroll.addView(inner);
        npBox.addView(npScroll, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        // first screen: exactly one screen tall
        npPage = new LinearLayout(this) {
            @Override protected void onMeasure(int w, int h) { int vh = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels; super.onMeasure(w, MeasureSpec.makeMeasureSpec(vh, MeasureSpec.EXACTLY)); }
        };
        npPage.setOrientation(LinearLayout.VERTICAL);
        inner.addView(npPage, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        npTop = Ui.row(Gravity.CENTER_VERTICAL);
        npTop.addView(Ui.iconButton("down", 48, 28, Ui.TEXT, 0, this::closeNP));
        LinearLayout tc = Ui.col(); tc.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView from = Ui.line("ИГРАЕТ ИЗ", 10.5f, 0xCCFFFFFF, false); from.setLetterSpacing(0.12f); from.setGravity(Gravity.CENTER); tc.addView(from, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        npSrc = Ui.line("", 13, Ui.TEXT, true); npSrc.setGravity(Gravity.CENTER); npSrc.setPadding(0, Ui.dp(3), 0, 0); tc.addView(npSrc, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        npTop.addView(tc, Ui.lpw(1));
        npTop.addView(Ui.iconButton("dots", 48, 24, Ui.TEXT, 0, () -> { if (P.cur != null) trackMenu(P.cur, null); }));
        npPage.addView(npTop);
        Fit fit = new Fit(this); fit.setPadding(Ui.dp(24), Ui.dp(18), Ui.dp(24), Ui.dp(18));
        npArt = Ui.cover(0, Ui.RCOVER + 2); npArt.setElevation(Ui.dp(14));
        fit.addView(npArt);
        // the back of the cover: what the track is (tap the cover to flip it, like on Windows)
        npBack = new FrameLayout(this); npBack.setElevation(Ui.dp(14));
        // opaque under the glass: a see-through view with elevation shows its own shadow through itself
        npBack.setBackground(Ui.glass() || Ui.aero() ? new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{Ui.round(Ui.shade(dom, 0.22f, 0.3f, 0.45f), Ui.aero() ? Math.min(Ui.RCOVER + 2, 6) : Ui.RCOVER + 2), Ui.card(Ui.RCOVER + 2)}) : Ui.round(Ui.shade(dom, 0.22f, 0.3f, 0.6f), Ui.RCOVER + 2));
        Ui.clip(npBack, Ui.RCOVER + 2);
        npBackBody = Ui.col(); npBackBody.setPadding(Ui.dp(20), Ui.dp(18), Ui.dp(20), Ui.dp(18));
        npBack.addView(npBackBody);
        npBack.setVisibility(View.GONE);
        fit.addView(npBack);
        npFlip = fit;
        fit.setOnTouchListener(coverGestures);
        npPage.addView(fit, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        LinearLayout body = Ui.col(); body.setPadding(Ui.dp(24), 0, Ui.dp(24), 0);
        LinearLayout meta = Ui.row(Gravity.CENTER_VERTICAL);
        LinearLayout mt = Ui.col();
        npTitle = Ui.line("", 22, Ui.TEXT, true); npTitle.setLetterSpacing(-0.01f);
        LinearLayout ar = Ui.row(Gravity.CENTER_VERTICAL); ar.setPadding(0, Ui.dp(5), 0, 0);
        npBadge = Ui.badge("yt"); ar.addView(npBadge);
        npArtist = Ui.line("", 15.5f, 0xBFFFFFFF, false); npArtist.setPadding(Ui.dp(7), 0, 0, 0); ar.addView(npArtist, Ui.lpw(1));
        mt.addView(npTitle); mt.addView(ar);
        meta.addView(mt, Ui.lpw(1));
        meta.addView(Ui.iconButton("plus", 44, 26, Ui.TEXT, 0, () -> { if (P.cur != null) addToPlaylist(P.cur); }));
        npLike = Ui.iconButton("heartLine", 44, 28, Ui.TEXT, 0, this::like); meta.addView(npLike);
        body.addView(meta);
        npSeek = new SeekBar(this); npSeek.setMax(1000);
        // rounded 4 dp track; the thumb sits on the track's ends, so at 0:00 it is a full circle, not half of one
        GradientDrawable trBg = Ui.round(0x40FFFFFF, 2), trFg = Ui.round(Color.WHITE, 2);
        android.graphics.drawable.LayerDrawable track = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{trBg, new android.graphics.drawable.ClipDrawable(trFg, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        track.setId(0, android.R.id.background); track.setId(1, android.R.id.progress);
        npSeek.setProgressDrawable(track);
        int seekCol = Ui.holo() || Ui.aero() ? Ui.ACCENT : Ui.TEXT;
        npSeek.setProgressTintList(ColorStateList.valueOf(seekCol));
        if (Build.VERSION.SDK_INT >= 29) { npSeek.setMinHeight(Ui.dp(4)); npSeek.setMaxHeight(Ui.dp(4)); }
        GradientDrawable thumb = oval(seekCol); thumb.setSize(Ui.dp(Ui.holo() ? 18 : 14), Ui.dp(Ui.holo() ? 18 : 14)); if (Ui.holo()) thumb.setStroke(Ui.dp(5), Ui.alpha(Ui.ACCENT, 0x55)); if (Ui.aero()) thumb.setStroke(Ui.dp(2), Color.WHITE); npSeek.setThumb(thumb);
        npSeek.setThumbOffset(Ui.dp(Ui.holo() ? 9 : 7));
        npSeek.setSplitTrack(false);
        npSeek.setPadding(Ui.dp(8), Ui.dp(16), Ui.dp(8), Ui.dp(8));
        body.setClipToPadding(false); body.setClipChildren(false);
        npSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user && P.dur > 0) npCur.setText(Ui.fmt(p / 1000.0 * P.dur)); }
            public void onStartTrackingTouch(SeekBar s) { seeking = true; }
            public void onStopTrackingTouch(SeekBar s) { seeking = false; if (P.dur > 0) { P.seek(s.getProgress() / 1000.0 * P.dur); lyLast = -2; } }
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); sl.leftMargin = -Ui.dp(8); sl.rightMargin = -Ui.dp(8);
        body.addView(npSeek, sl);
        LinearLayout times = Ui.row(Gravity.CENTER_VERTICAL);
        npCur = Ui.line("0:00", 11.5f, 0xB3FFFFFF, false); npDur = Ui.line("0:00", 11.5f, 0xB3FFFFFF, false);
        times.addView(npCur, Ui.lpw(1)); times.addView(npDur);
        body.addView(times);
        LinearLayout ctl = Ui.row(Gravity.CENTER_VERTICAL); ctl.setPadding(0, Ui.dp(12), 0, Ui.dp(6));
        npShuffle = Ui.iconButton("shuffle", 48, 26, Ui.TEXT, 0, () -> { P.shuffle = !P.shuffle; toast(P.shuffle ? "Перемешивание включено" : "Перемешивание выключено"); paintNP(); });
        npPlay = Ui.iconButton("play", Ui.aero() ? 78 : 70, 32, Ui.playIcon(), Ui.TEXT, () -> P.toggle()); npPlay.setBackground(Ui.ripple(Ui.playOrb(), true)); if (Ui.aero()) npPlay.setElevation(Ui.dp(8));
        npRepeat = Ui.iconButton("repeat", 48, 26, Ui.TEXT, 0, () -> { P.repeat = (P.repeat + 1) % 3; toast(P.repeat == 0 ? "Повтор выключен" : P.repeat == 1 ? "Повтор очереди" : "Повтор трека"); paintNP(); });
        View[] cs = {npShuffle, Ui.iconButton("prev", 60, 38, Ui.TEXT, 0, () -> P.prev()), npPlay, Ui.iconButton("next", 60, 38, Ui.TEXT, 0, () -> P.next(false)), npRepeat};
        for (int i = 0; i < cs.length; i++) { ctl.addView(cs[i]); if (i < cs.length - 1) ctl.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1)); }
        body.addView(ctl);
        LinearLayout acts = Ui.row(Gravity.CENTER_VERTICAL); acts.setPadding(0, 0, 0, Ui.dp(10));
        npDislike = Ui.iconButton("broken", 44, 22, 0xCCFFFFFF, 0, () -> dislike(P.cur)); acts.addView(npDislike);
        acts.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        acts.addView(Ui.iconButton("lyrics", 44, 22, 0xCCFFFFFF, 0, this::openLyrics));
        acts.addView(Ui.iconButton("share", 44, 22, 0xCCFFFFFF, 0, () -> share(P.cur)));
        acts.addView(Ui.iconButton("queue", 44, 22, 0xCCFFFFFF, 0, this::openQueue));
        body.addView(acts);
        npPage.addView(body);

        // below the first screen: lyrics card and what plays next
        lyCard = Ui.col(); lyCard.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(18));
        lyHead = Ui.row(Gravity.CENTER_VERTICAL);
        lyHead.addView(Ui.line("Текст песни", 17, Color.WHITE, true), Ui.lpw(1));
        lyHead.addView(Ui.iconButton("expand", 36, 20, Color.WHITE, 0x33000000, this::openLyrics));
        lyCard.addView(lyHead);
        lyFrame = new Free(this);
        lyList = Ui.col();
        lyFrame.addView(lyList, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        LinearLayout.LayoutParams lfl = new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(330)); lfl.topMargin = Ui.dp(8);
        lyCard.addView(lyFrame, lfl);
        Ui.clickable(lyCard, this::openLyrics);
        LinearLayout.LayoutParams lcl = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); lcl.setMargins(Ui.dp(16), Ui.dp(4), Ui.dp(16), Ui.dp(14));
        inner.addView(lyCard, lcl);
        lyCard.setVisibility(prefs.getBoolean("npLyrics", true) ? View.VISIBLE : View.GONE);
        nextCard = Ui.col(); nextCard.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(12), Ui.dp(10));
        LinearLayout nh = Ui.row(Gravity.CENTER_VERTICAL);
        nh.addView(Ui.line("Далее в очереди", 17, Color.WHITE, true), Ui.lpw(1));
        TextView all = Ui.text("Вся очередь", 13, Color.WHITE, true); all.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8)); all.setBackground(Ui.ripple(Ui.round(0x33FFFFFF, 16), true)); Ui.clickable(all, this::openQueue);
        nh.addView(all);
        nextCard.addView(nh);
        npNext = Ui.col(); npNext.setPadding(0, Ui.dp(6), 0, 0);
        nextCard.addView(npNext);
        LinearLayout.LayoutParams ncl = new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP); ncl.setMargins(Ui.dp(16), 0, Ui.dp(16), 0);
        inner.addView(nextCard, ncl);
        nextCard.setVisibility(prefs.getBoolean("npNext", true) ? View.VISIBLE : View.GONE);
        npEnd = new View(this); inner.addView(npEnd, new LinearLayout.LayoutParams(1, Ui.dp(40)));

        // full-screen lyrics
        lyFull = new FrameLayout(this); lyFull.setClickable(true);
        LinearLayout lf = Ui.col();
        LinearLayout lt = Ui.row(Gravity.CENTER_VERTICAL); lt.setPadding(Ui.dp(8), Ui.dp(4), Ui.dp(16), Ui.dp(4));
        lt.addView(Ui.iconButton("down", 48, 28, Color.WHITE, 0, this::closeLyrics));
        LinearLayout ltc = Ui.col(); ltc.setPadding(Ui.dp(6), 0, 0, 0);
        lyFullTitle = Ui.line("", 15, Color.WHITE, true); lyFullArtist = Ui.line("", 13, 0xCCFFFFFF, false); lyFullArtist.setPadding(0, Ui.dp(3), 0, 0);
        ltc.addView(lyFullTitle); ltc.addView(lyFullArtist);
        lt.addView(ltc, Ui.lpw(1));
        lf.addView(lt);
        lyFullFrame = new Free(this); lyFullFrame.setPadding(Ui.dp(24), 0, Ui.dp(24), 0);
        lf.addView(lyFullFrame, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        LinearLayout lc = Ui.row(Gravity.CENTER_VERTICAL); lc.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(16), Ui.dp(10));
        lc.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        lyFullPlay = Ui.iconButton("play", 60, 28, Ui.playIcon(), Color.WHITE, () -> P.toggle()); lyFullPlay.setBackground(Ui.ripple(Ui.playOrb(), true));
        lc.addView(lyFullPlay);
        lc.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        lf.addView(lc);
        lyFull.addView(lf, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        lyFull.setVisibility(View.GONE);
        lyFullFrame.setOnTouchListener(lyDrag);
        npBox.addView(lyFull, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        // queue
        qBox = Ui.col(); qBox.setBackgroundColor(Ui.BG); qBox.setClickable(true);
        LinearLayout qt = Ui.row(Gravity.CENTER_VERTICAL); qt.setPadding(Ui.dp(8), Ui.dp(4), Ui.dp(16), Ui.dp(8));
        qt.addView(Ui.iconButton("down", 48, 28, Ui.TEXT, 0, () -> qBox.setVisibility(View.GONE)));
        TextView qh = Ui.line("Очередь", 20, Ui.TEXT, true); qh.setPadding(Ui.dp(8), 0, 0, 0); qt.addView(qh, Ui.lpw(1));
        qBox.addView(qt);
        qList = new ListView(this); qList.setDivider(null); qList.setSelector(new ColorDrawable(Color.TRANSPARENT)); qList.setVerticalScrollBarEnabled(false);
        qBox.addView(qList, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
        qBox.setVisibility(View.GONE);
        npBox.addView(qBox, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        npBox.setVisibility(View.GONE);
        root.addView(npBox, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        paintColors();
    }
    FrameLayout lyFullPlay;
    /** Colours that follow the cover: player background, mini player, lyrics card. */
    void paintColors() {
        int deep = Ui.shade(dom, 0.30f, 0.35f, 0.75f), mid = Ui.shade(dom, 0.46f, 0.35f, 0.75f), card = Ui.shade(dom, 0.44f, 0.4f, 0.8f);
        if (miniCard != null) miniCard.setBackground(Ui.ripple(Ui.glass() ? glassCapsule() : Ui.aero() ? Ui.card(6) : Ui.round(Ui.BLUR_NP ? Ui.SURF : deep, Ui.RC + 2), true));
        if (appBox != null && Ui.glass()) appBox.setBackground(Ui.appBg(dom));
        if (npShade != null) {
            if (Ui.BLUR_NP) npShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.alpha(Ui.BG, 0x55), Ui.alpha(Ui.BG, 0xBB), Ui.alpha(Ui.BG, 0xF0)}));
            else npShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{mid, deep, Ui.shade(dom, 0.14f, 0.3f, 0.7f), Ui.BG}));
        }
        if (lyCard != null) lyCard.setBackground(Ui.round(Ui.BLUR_NP ? Ui.alpha(Color.BLACK, 0x55) : card, 12));
        if (nextCard != null) nextCard.setBackground(Ui.round(Ui.BLUR_NP ? Ui.alpha(Color.BLACK, 0x55) : Ui.alpha(Color.WHITE, 0x12), 12));
        if (lyFull != null) lyFull.setBackgroundColor(Ui.BLUR_NP ? Ui.shade(dom, 0.28f, 0.3f, 0.7f) : card);
    }
    void openNP() {
        if (P.cur == null) return;
        npOpen = true; npBox.setVisibility(View.VISIBLE); navColor(true);
        npScroll.scrollTo(0, 0);
        npBox.setTranslationY(root.getHeight()); npBox.animate().translationY(0).setDuration(280).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        paintNP(); lyLast = -2; checkClip();
    }
    void closeNP() {
        npOpen = false; stopClip(); clipFor = ""; navColor(false);
        npBox.animate().translationY(root.getHeight()).setDuration(220).withEndAction(() -> { if (!npOpen) { npBox.setVisibility(View.GONE); lyFull.setVisibility(View.GONE); qBox.setVisibility(View.GONE); moveLyrics(lyFrame, false); unflipNow(); } }).start();
    }

    // ═════════ cover: tap to flip, swipe left / right for the next / previous track ═════════
    FrameLayout npBack; LinearLayout npBackBody; Fit npFlip; boolean flipped, flipping, landscapeNP; String backFor = "";
    final View.OnTouchListener coverGestures = new View.OnTouchListener() {
        float x0, y0; boolean horiz, moved; android.view.VelocityTracker vt;
        @Override public boolean onTouch(View v, MotionEvent e) {
            View face = flipped ? npBack : npArt;
            float dx = e.getRawX() - x0, dy = e.getRawY() - y0; int slop = Ui.dp(10);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX(); y0 = e.getRawY(); horiz = false; moved = false;
                    if (vt != null) vt.recycle(); vt = android.view.VelocityTracker.obtain(); vt.addMovement(e);
                    face.animate().cancel();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (vt != null) vt.addMovement(e);
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                    if (!horiz && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) { horiz = true; v.getParent().requestDisallowInterceptTouchEvent(true); }
                    if (horiz) { face.setTranslationX(dx); face.setRotation(dx / 45f); face.setAlpha(Math.max(0.35f, 1 - Math.abs(dx) / (v.getWidth() * 1.3f))); }
                    return true;
                case MotionEvent.ACTION_UP: {
                    float vel = 0; if (vt != null) { vt.addMovement(e); vt.computeCurrentVelocity(1000); vel = vt.getXVelocity(); vt.recycle(); vt = null; }
                    if (horiz) { if (Math.abs(dx) > v.getWidth() * 0.26f || (Math.abs(vel) > Ui.dp(700) && Math.signum(vel) == Math.signum(dx))) swipeTrack(dx < 0); else springBack(face); }
                    else if (!moved) flip();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    if (vt != null) { vt.recycle(); vt = null; }
                    springBack(face);
                    return true;
            }
            return false;
        }
    };
    void springBack(View f) { f.animate().translationX(0).rotation(0).alpha(1f).setDuration(200).setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start(); }
    void swipeTrack(final boolean next) {
        if (P.cur == null) return;
        final View f = flipped ? npBack : npArt;
        final float out = (next ? -1 : 1) * npFlip.getWidth() * 1.1f;
        f.animate().translationX(out).rotation(out / 45f).alpha(0f).setDuration(170).setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(() -> {
            f.setTranslationX(0); f.setRotation(0); f.setAlpha(1f);
            unflipNow();
            if (next) P.next(false); else if (P.i > 0) P.playAt(P.i - 1); else P.seek(0);
            npArt.setTranslationX(-out * 0.6f); npArt.setAlpha(0f);
            npArt.animate().translationX(0).alpha(1f).setDuration(240).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
        }).start();
    }
    void flip() {
        if (flipping || P.cur == null) return;
        flipping = true;
        final View from = flipped ? npBack : npArt, to = flipped ? npArt : npBack;
        float cd = 9000 * Ui.density; from.setCameraDistance(cd); to.setCameraDistance(cd);
        if (!flipped) fillBack();
        from.animate().rotationY(90).setDuration(140).setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(() -> {
            from.setVisibility(View.GONE); from.setRotationY(0);
            to.setRotationY(-90); to.setVisibility(View.VISIBLE);
            flipped = !flipped;
            to.animate().rotationY(0).setDuration(160).setInterpolator(new android.view.animation.DecelerateInterpolator()).withEndAction(() -> flipping = false).start();
        }).start();
    }
    void unflipNow() {
        if (npBack == null) return;
        npBack.animate().cancel(); npArt.animate().cancel();
        npBack.setVisibility(View.GONE); npBack.setRotationY(0); npArt.setVisibility(View.VISIBLE); npArt.setRotationY(0);
        flipped = false; flipping = false;
    }
    void backRow(String k, String v) {
        if (v == null || v.trim().isEmpty()) return;
        LinearLayout r = Ui.col(); r.setPadding(0, Ui.dp(10), 0, 0);
        TextView a = Ui.line(k.toUpperCase(), 10.5f, 0x99FFFFFF, true); a.setLetterSpacing(0.08f); r.addView(a);
        TextView b = Ui.lines(v, 14.5f, Color.WHITE, false, 3); b.setPadding(0, Ui.dp(3), 0, 0); r.addView(b);
        npBackBody.addView(r);
    }
    void fillBack() {
        final Track t = P.cur; if (t == null) return;
        if (t.key().equals(backFor)) return;
        backFor = t.key();
        // opaque under the glass: a see-through view with elevation shows its own shadow through itself
        npBack.setBackground(Ui.glass() || Ui.aero() ? new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{Ui.round(Ui.shade(dom, 0.22f, 0.3f, 0.45f), Ui.aero() ? Math.min(Ui.RCOVER + 2, 6) : Ui.RCOVER + 2), Ui.card(Ui.RCOVER + 2)}) : Ui.round(Ui.shade(dom, 0.22f, 0.3f, 0.6f), Ui.RCOVER + 2));
        npBackBody.removeAllViews();
        TextView h = Ui.line("О ТРЕКЕ", 11, 0xB3FFFFFF, true); h.setLetterSpacing(0.12f); npBackBody.addView(h);
        TextView ti = Ui.lines(t.title, 21, Color.WHITE, true, 3); ti.setPadding(0, Ui.dp(8), 0, 0); npBackBody.addView(ti);
        TextView ar = Ui.lines(t.artist, 15, 0xCCFFFFFF, false, 2); ar.setPadding(0, Ui.dp(4), 0, Ui.dp(4)); npBackBody.addView(ar);
        backRow("Альбом", t.album);
        backRow("Длительность", P.dur > 0 ? Ui.fmt(P.dur) : t.durText);
        backRow("Источник", "sc".equals(t.src) ? "SoundCloud" : "local".equals(t.src) ? "Файл на телефоне" : "YouTube Music");
        if ("yt".equals(t.src) && engineReady) {
            final TextView wait = Ui.text("Ищу авторов…", 12.5f, 0x99FFFFFF, false); wait.setPadding(0, Ui.dp(12), 0, 0); npBackBody.addView(wait);
            engine.eng("credits", d -> {
                if (P.cur == null || !t.key().equals(P.cur.key()) || !t.key().equals(backFor)) return;
                npBackBody.removeView(wait);
                JSONArray it = d.optJSONArray("items");
                if (it != null) for (int i = 0; i < it.length() && i < 8; i++) { JSONObject o = it.optJSONObject(i); if (o != null) backRow(o.optString("role"), o.optString("names")); }
            }, "videoId", t.videoId);
        }
        TextView hint = Ui.text("Нажмите — обложка перевернётся обратно", 11.5f, 0x80FFFFFF, false); hint.setPadding(0, Ui.dp(16), 0, 0); npBackBody.addView(hint);
    }
    void openQueue() {
        if (P.cur == null) return;
        qList.setAdapter(new Tracks(P.list, P.name, null) {
            @Override public View getView(int i, View conv, ViewGroup parent) {
                View v = super.getView(i, conv, parent);
                final int k = i; v.setOnClickListener(x -> P.playAt(k));
                return v;
            }
        });
        if (P.i >= 0) qList.setSelectionFromTop(P.i, Ui.dp(60));
        qBox.setVisibility(View.VISIBLE);
    }
    void openLyrics() {
        if (P.cur == null) return;
        lyFullTitle.setText(P.cur.title); lyFullArtist.setText(P.cur.artist);
        lyFull.setVisibility(View.VISIBLE); lyFull.setAlpha(0f); lyFull.animate().alpha(1f).setDuration(180).start();
        moveLyrics(lyFullFrame, true);
    }
    void closeLyrics() { lyFull.setVisibility(View.GONE); moveLyrics(lyFrame, false); }
    boolean lyBig = false;
    void moveLyrics(FrameLayout to, boolean big) {
        if (lyList.getParent() == to) return;
        if (lyList.getParent() != null) ((ViewGroup) lyList.getParent()).removeView(lyList);
        to.addView(lyList, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        lyBig = big;
        for (Line l : ly) l.v.setTextSize(TypedValue.COMPLEX_UNIT_SP, big ? 28 : 22);
        if (lyPlain != null) lyPlain.setTextSize(TypedValue.COMPLEX_UNIT_SP, big ? 22 : 18);
        lyList.setTranslationY(0); lyManual = 0; lyLast = -2;
        if (ly.isEmpty()) lyList.post(() -> lyList.setTranslationY(lyPlain != null ? 0 : lyClamp(to.getHeight() * 0.2f)));
    }
    void paintUpNext() {
        if (npNext == null) return;
        npNext.removeAllViews();
        int shown = 0;
        for (int k = P.i + 1; k < P.list.size() && shown < 4; k++, shown++) {
            final Track t = P.list.get(k); final int idx = k;
            LinearLayout r = Ui.row(Gravity.CENTER_VERTICAL); r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
            r.setBackground(Ui.ripple(new ColorDrawable(Color.TRANSPARENT), true));
            ImageView cv = Ui.cover(44, Ui.RCOVER); Ui.load(cv, t.art, Ui.dp(88)); r.addView(cv);
            LinearLayout m = Ui.col(); m.setPadding(Ui.dp(12), 0, Ui.dp(6), 0);
            m.addView(Ui.line(t.title, 14.5f, Color.WHITE, false)); TextView a = Ui.line(t.artist, 12.5f, 0xB3FFFFFF, false); a.setPadding(0, Ui.dp(3), 0, 0); m.addView(a);
            r.addView(m, Ui.lpw(1));
            Ui.clickable(r, () -> P.playAt(idx));
            npNext.addView(r);
        }
        if (shown == 0) { TextView e = Ui.text("Дальше — похожие треки (радио YouTube Music)", 13, 0xB3FFFFFF, false); e.setPadding(0, Ui.dp(8), 0, Ui.dp(8)); npNext.addView(e); }
    }
    void paintNP() {
        Track t = P.cur; if (t == null) return;
        npTitle.setText(t.title.isEmpty() ? "Загружаю…" : t.title); npArtist.setText(t.artist);
        String b = "sc".equals(t.src) ? "SoundCloud" : "local".equals(t.src) ? "На телефоне" : "YouTube";
        Ui.paintBadge(npBadge, b, Ui.srcColor(t.src));
        npSrc.setText(P.name == null || P.name.isEmpty() ? "Сейчас играет" : P.name);
        Ui.setIcon(Ui.iconOf(npPlay), P.playing ? "pause" : "play", Ui.playIcon());
        Ui.setIcon(Ui.iconOf(lyFullPlay), P.playing ? "pause" : "play", Ui.playIcon());
        boolean l = likedNow();
        Ui.setIcon(Ui.iconOf(npLike), l ? "heart" : "heartLine", l ? Ui.ACCENT : Ui.TEXT);
        Ui.setIcon(Ui.iconOf(npDislike), "broken", isDisliked(t) || t.disliked ? Ui.ACCENT : 0xCCFFFFFF);
        Ui.setIcon(Ui.iconOf(npShuffle), "shuffle", P.shuffle ? Ui.ACCENT : Ui.TEXT);
        Ui.setIcon(Ui.iconOf(npRepeat), P.repeat == 2 ? "repeat1" : "repeat", P.repeat > 0 ? Ui.ACCENT : Ui.TEXT);
        lyFullTitle.setText(t.title); lyFullArtist.setText(t.artist);
        paintUpNext();
    }

    // ═════════ Player.View ═════════
    String lastArt = "", lastMedia = "", lastKey = "", lyFor = "";
    String lastTitle = "";
    /** Puts the corrected name and cover into every saved copy of the track (recent, own likes, playlists). */
    void fixStored(Track t) {
        try {
            for (String k : new String[]{"recent", "myLikes"}) {
                JSONArray a = jarr(k); boolean any = false;
                for (int j = 0; j < a.length(); j++) { JSONObject x = a.optJSONObject(j); if (x != null && Track.from(x, "yt").key().equals(t.key())) { x.put("title", t.title); x.put("artist", t.artist); x.put("art", t.art); any = true; } }
                if (any) prefs.edit().putString(k, a.toString()).apply();
            }
            JSONArray pl = jarr("playlists"); boolean pany = false;
            for (int j = 0; j < pl.length(); j++) {
                JSONArray items = pl.optJSONObject(j) == null ? null : pl.optJSONObject(j).optJSONArray("items");
                for (int q = 0; items != null && q < items.length(); q++) { JSONObject x = items.optJSONObject(q); if (x != null && Track.from(x, "yt").key().equals(t.key())) { x.put("title", t.title); x.put("artist", t.artist); x.put("art", t.art); pany = true; } }
            }
            if (pany) prefs.edit().putString("playlists", pl.toString()).apply();
        } catch (Exception ignored) {}
    }
    @Override public void onTrack() {
        Track t = P.cur; if (t == null) return;
        miniWrap.setVisibility(View.VISIBLE);
        miniTitle.setText(t.title.isEmpty() ? "Загружаю…" : t.title); miniArtist.setText(t.artist);
        if (!t.art.equals(lastArt)) {
            lastArt = t.art;
            Ui.load(miniArt, t.art, Ui.dp(84));
            Ui.load(npArt, t.art, Ui.dp(400), b -> { dom = Ui.dominant(b, 0xFF404040); paintColors(); });
            if (Ui.BLUR_NP) Ui.load(npBg, t.art, Ui.dp(160));
        }
        if (t.key().equals(lastKey) && !t.title.isEmpty() && !t.title.equals(lastTitle) && !lastTitle.isEmpty()) fixStored(t);   // the track turned out to be another song than its saved name said
        lastTitle = t.title;
        if (!t.key().equals(lastKey)) {
            lastKey = t.key(); backFor = ""; if (flipped && !flipping) unflipNow();
            if (!t.title.isEmpty()) {
                JSONArray r = jarr("recent"), n = new JSONArray(); n.put(t.json());
                for (int i = 0; i < r.length() && n.length() < 20; i++) if (!Track.from(r.optJSONObject(i), "yt").key().equals(t.key())) n.put(r.optJSONObject(i));
                prefs.edit().putString("recent", n.toString()).apply();
            }
        }
        if (!(t.key() + "|" + t.title).equals(lyFor)) { lyFor = t.key() + "|" + t.title; loadLyrics(t); }
        if (!prefs.getBoolean("battAsked", false) && !"local".equals(t.src)) { prefs.edit().putBoolean("battAsked", true).apply(); Ui.main.postDelayed(() -> askBattery(false), 1500); }
        onState();
        if (npOpen) { paintNP(); checkClip(); } else paintUpNext();
    }
    @Override public void onState() {
        if (P.cur == null) return;
        Ui.setIcon(Ui.iconOf(miniPlay), P.playing ? "pause" : "play", Ui.TEXT);
        boolean l = likedNow();
        Ui.setIcon(Ui.iconOf(miniLike), l ? "heart" : "heartLine", l ? Ui.ACCENT : Ui.TEXT);
        if (npOpen) { Ui.setIcon(Ui.iconOf(npPlay), P.playing ? "pause" : "play", Ui.playIcon()); Ui.setIcon(Ui.iconOf(lyFullPlay), P.playing ? "pause" : "play", Ui.playIcon()); Ui.setIcon(Ui.iconOf(npLike), l ? "heart" : "heartLine", l ? Ui.ACCENT : Ui.TEXT); }
        try {
            JSONObject m = new JSONObject(); m.put("title", P.cur.title); m.put("artist", P.cur.artist); m.put("art", P.cur.art.startsWith("http") ? P.cur.art : ""); m.put("playing", P.playing);
            m.put("dur", Math.round(P.dur));
            String s = m.toString();
            // the system extrapolates the position itself; send it again only when it drifts (a seek, buffering) or the track/state changes
            long now = System.currentTimeMillis();
            double expected = mediaPos + (P.playing && mediaWasPlaying ? (now - mediaAt) / 1000.0 : 0);
            boolean drift = Math.abs(expected - P.time) > 2.5;
            if (!s.equals(lastMedia) || drift) {
                lastMedia = s; mediaPos = P.time; mediaAt = now; mediaWasPlaying = P.playing;
                m.put("pos", P.time);
                PlaybackService.update(this, m.toString());
            }
        } catch (Exception ignored) {}
    }
    double mediaPos = -99; long mediaAt = 0; boolean mediaWasPlaying = false;
    @Override public void onReady(JSONObject acc) {
        account = acc == null ? new JSONObject() : acc; engineReady = true;
        engine.eng("audioOnly", null, "value", true);
        applyEq();
        if (homeBody != null && cached("home") == null) engine.eng("home", d -> { if (d.optJSONArray("sections") != null && d.optJSONArray("sections").length() > 0) { prefs.edit().putString("home", d.toString()).apply(); paintHome(d); } });
        if ("settings".equals(tab) && stack.size() == 1) showTab("settings");
    }
    final Runnable tick = new Runnable() { public void run() {
        P.tick();
        if (P.cur != null && miniBar != null) {
            double p = P.dur > 0 ? Math.min(1, P.time / P.dur) : 0;
            miniBar.setScaleX((float) p);
            if (npOpen && !seeking) { npSeek.setProgress((int) (p * 1000)); npCur.setText(Ui.fmt(P.time)); npDur.setText(Ui.fmt(P.dur)); syncClip(); }
        }
        Ui.main.postDelayed(this, 250);
    } };

    // ═════════ lyrics (LRCLIB, YouTube Music fallback), word by word ═════════
    static final class Line { double t; String text; double[] ws, we; int[] wa, wb; TextView v; }
    final List<Line> ly = new ArrayList<>();
    TextView lyPlain; JSONObject lyRes; boolean lyNet, lyYtm; String lyMsgText;
    int lyReq = 0, lyLast = -2; double lyDur = 0, smooth = 0; boolean lyTempo = false; long lyFrame0 = 0, lyManual = 0; String lySig = "";
    static final Pattern TEMPO = Pattern.compile("(?i)(slowed|sped|speed up|nightcore|daycore)");
    static String clean(String t) { return t.replaceAll("(?i)\\s*[(\\[][^)\\]]*(slowed|sped|reverb|nightcore|official|video|audio|lyric|mv|remaster|hd|hq|клип)[^)\\]]*[)\\]]", "").replaceAll("(?i)\\s*-\\s*(official|lyric).*$", "").trim(); }
    void lyMsg(String s) {
        lyMsgText = s; lyRes = null; ly.clear(); lyPlain = null;
        lyList.removeAllViews(); lyList.setTranslationY(0);
        TextView t = Ui.text(s, 18, 0xCCFFFFFF, true); t.setPadding(0, Ui.dp(24), 0, Ui.dp(24));
        lyList.addView(t, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
    }
    void loadLyrics(final Track it) {
        final int my = ++lyReq; ly.clear(); lyLast = -2; lyDur = 0;
        lyMsg("Ищу текст…");
        if (it.title.isEmpty()) return;   // the title comes a moment later (track opened from a link)
        if (!online) { lyMsg("Текст недоступен без интернета"); return; }
        lyTempo = TEMPO.matcher(it.title).find();
        String a = it.artist.split("•|·|,| и | & | feat\\.| ft\\.| x ")[0].replaceAll("(?i)\\s*-\\s*topic$", "").replaceAll("(?i)vevo$", "").trim();
        String t = clean(it.title);
        if (!a.isEmpty() && t.toLowerCase().startsWith(a.toLowerCase())) { String r = t.substring(a.length()).replaceAll("^\\s*[—–-]\\s*", ""); if (!r.isEmpty()) t = r; }
        final String get = "https://lrclib.net/api/get?track_name=" + enc(t) + "&artist_name=" + enc(a);
        final String s1 = "https://lrclib.net/api/search?track_name=" + enc(t) + "&artist_name=" + enc(a);
        final String s2 = "https://lrclib.net/api/search?q=" + enc(t + " " + a);
        final boolean[] net = {false};
        final Engine.Cb finish = res -> {
            if (my != lyReq) return;
            if ((res == null || (res.optString("syncedLyrics").isEmpty() && res.optString("plainLyrics").isEmpty())) && "yt".equals(it.src)) { ytLyrics(it, my, 0, net[0]); return; }
            showLyrics(res, net[0], false);
        };
        final Engine.Cb searchQ = r2 -> { if (r2.optInt("status") == 0) net[0] = true; finish.on(pickBest(r2)); };
        final Engine.Cb search1 = r1 -> { if (r1.optInt("status") == 0) net[0] = true; JSONObject best = pickBest(r1); if (best != null) finish.on(best); else Engine.fetch(s2, searchQ); };
        if (lyTempo) Engine.fetch(s1, search1);
        else Engine.fetch(get, r -> {
            if (r.optInt("status") == 0) net[0] = true;
            JSONObject o = null; try { if (r.optInt("status") == 200) o = new JSONObject(r.optString("body")); } catch (Exception ignored) {}
            if (o != null && !o.optString("syncedLyrics").isEmpty()) finish.on(o); else Engine.fetch(s1, search1);
        });
    }
    JSONObject pickBest(JSONObject r) {
        try {
            if (r.optInt("status") != 200) return null;
            JSONArray a = new JSONArray(r.optString("body"));
            JSONObject best = null; double score = -1e9;
            for (int i = 0; i < a.length(); i++) { JSONObject x = a.optJSONObject(i); double sc = (x.optString("syncedLyrics").isEmpty() ? 0 : 1000) - Math.abs(x.optDouble("duration", 0) - (P.dur > 0 ? P.dur : x.optDouble("duration", 0))); if (sc > score) { score = sc; best = x; } }
            return best;
        } catch (Exception e) { return null; }
    }
    void ytLyrics(final Track it, final int my, final int attempt, final boolean net) {
        Ui.main.postDelayed(() -> {
            if (my != lyReq || P.cur == null || !it.key().equals(P.cur.key())) return;
            engine.eng("lyrics", y -> {
                if (my != lyReq) return;
                String text = y.optString("text", "");
                if (!text.isEmpty()) { JSONObject o = new JSONObject(); try { o.put("plainLyrics", text); } catch (Exception ignored) {} showLyrics(o, net, true); }
                else if (attempt < 2) ytLyrics(it, my, attempt + 1, net);
                else showLyrics(null, net, false);
            }, "videoId", it.videoId);
        }, 1500 + attempt * 1500);
    }
    void showLyrics(JSONObject res, boolean net, boolean ytm) {
        String synced = res == null ? "" : res.optString("syncedLyrics", ""), plain = res == null ? "" : res.optString("plainLyrics", "");
        if ((synced.isEmpty() || "null".equals(synced)) && (plain.isEmpty() || "null".equals(plain))) {
            lyMsg(res != null && res.optBoolean("instrumental") ? "♪ Инструментал" : net ? "Нет связи с сервером текстов" : "Текст для этой песни не найден");
            return;
        }
        lyRes = res; lyNet = net; lyYtm = ytm; lyMsgText = null;
        ly.clear(); lyList.removeAllViews(); lyLast = -2; lyPlain = null; lyList.setTranslationY(0);
        lyDur = res.optDouble("duration", 0);
        if (!synced.isEmpty() && !"null".equals(synced)) {
            Pattern tag = Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\]");
            for (String raw : synced.split("\\r?\\n")) {
                Matcher m = tag.matcher(raw); String txt = raw.replaceAll("\\[[^\\]]*\\]", "").replaceAll("<[^>]*>", "").replaceAll("\\s+", " ").trim();
                while (m.find()) { Line l = new Line(); l.t = Integer.parseInt(m.group(1)) * 60 + Double.parseDouble(m.group(2)); l.text = txt; ly.add(l); }
            }
            Collections.sort(ly, (x, y) -> Double.compare(x.t, y.t));
            for (int i = 0; i < ly.size(); i++) {
                final Line l = ly.get(i);
                double end = i + 1 < ly.size() ? Math.min(ly.get(i + 1).t, l.t + 9) : l.t + 6;
                String[] words = l.text.isEmpty() ? new String[0] : l.text.split(" ");
                l.ws = new double[words.length]; l.we = new double[words.length]; l.wa = new int[words.length]; l.wb = new int[words.length];
                double span = Math.max(0.6, (end - l.t) * 0.85), total = 0; for (String w : words) total += w.length() + 1.5;
                double at = l.t; int pos = 0;
                for (int k = 0; k < words.length; k++) { double d = span * (words[k].length() + 1.5) / Math.max(1, total); l.ws[k] = at; l.we[k] = at + d; at += d; l.wa[k] = pos; l.wb[k] = pos + words[k].length(); pos += words[k].length() + 1; }
                l.v = Ui.text(l.text.isEmpty() ? "♪" : l.text, lyBig ? 28 : 22, 0x66FFFFFF, true);
                l.v.setPadding(0, Ui.dp(8), 0, Ui.dp(8)); l.v.setLineSpacing(0, 1.1f);
                lyList.addView(l.v, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            }
            lyList.post(() -> { if (!ly.isEmpty()) { FrameLayout host = (FrameLayout) lyList.getParent(); if (host != null) lyList.setTranslationY(lyClamp(host.getHeight() * 0.2f)); } });
        } else {
            lyPlain = Ui.text(plain, lyBig ? 22 : 18, Color.WHITE, true); lyPlain.setLineSpacing(0, 1.35f);
            lyList.addView(lyPlain, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            TextView src = Ui.text(ytm ? "Текст: YouTube Music" : "Текст: LRCLIB", 12, 0xB3FFFFFF, false); src.setPadding(0, Ui.dp(20), 0, Ui.dp(20)); lyList.addView(src);
        }
    }
    float lyClamp(float y) {
        FrameLayout host = (FrameLayout) lyList.getParent(); if (host == null) return y;
        float H = host.getHeight(), L = lyList.getHeight();
        float max = ly.isEmpty() ? 0 : H * 0.35f, min = Math.min(0, H * 0.5f - L);
        if (ly.isEmpty() && L > H) min = H - L - Ui.dp(20);
        return Math.max(min, Math.min(max, y));
    }
    /** Drag the full-screen lyrics; a tap on a line jumps there. */
    final View.OnTouchListener lyDrag = new View.OnTouchListener() {
        float y0, t0; boolean drag;
        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: y0 = e.getRawY(); t0 = lyList.getTranslationY(); drag = false; lyList.animate().cancel(); return true;
                case MotionEvent.ACTION_MOVE: { float d = e.getRawY() - y0; if (!drag && Math.abs(d) > Ui.dp(8)) drag = true; if (drag) { lyList.setTranslationY(lyClamp(t0 + d)); lyManual = System.currentTimeMillis(); } return true; }
                case MotionEvent.ACTION_UP:
                    if (!drag && !ly.isEmpty()) {
                        float y = e.getY() - v.getPaddingTop() - lyList.getTranslationY();
                        for (Line l : ly) if (y >= l.v.getTop() && y < l.v.getBottom()) { P.seek(Math.max(0, l.t / ratio())); lyManual = 0; lyLast = -2; break; }
                    }
                    return true;
            }
            return true;
        }
    };
    double ratio() { double d = P.dur; if (lyDur <= 0 || d <= 0) return 1; double k = lyDur / d; return k < .55 || k > 1.8 ? 1 : (lyTempo || Math.abs(k - 1) > .04 ? k : 1); }
    void follow(int i) {
        FrameLayout host = (FrameLayout) lyList.getParent();
        if (host == null || host.getHeight() == 0) return;
        View v = ly.get(Math.max(0, i)).v;
        if (v.getHeight() == 0) { lyLast = -2; return; }
        float target = host.getHeight() * (lyBig ? 0.36f : 0.3f) - (v.getTop() + v.getHeight() / 2f);
        lyList.animate().translationY(lyClamp(target)).setDuration(380).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
    }
    final Runnable lyFrameTick = new Runnable() { public void run() {
        Ui.main.postDelayed(this, 40);
        long now = System.currentTimeMillis(); double dt = lyFrame0 == 0 ? 0 : Math.min(0.1, (now - lyFrame0) / 1000.0); lyFrame0 = now;
        if (!npOpen || ly.isEmpty() || P.cur == null) return;
        if (lyCard.getVisibility() != View.VISIBLE && lyFull.getVisibility() != View.VISIBLE) return;
        if (P.playing) smooth += dt;
        if (Math.abs(smooth - P.time) > 0.3 || !P.playing) smooth = P.time;
        double t = smooth * ratio();
        int lo = 0, hi = ly.size() - 1, i = -1; double tl = t + 0.35;
        while (lo <= hi) { int m = (lo + hi) >> 1; if (ly.get(m).t <= tl) { i = m; lo = m + 1; } else hi = m - 1; }
        boolean free = lyManual == 0 || now - lyManual > 4000;
        if (lyManual != 0 && free) { lyManual = 0; lyLast = -2; }
        if (i != lyLast) {
            for (int k = 0; k < ly.size(); k++) { Line l = ly.get(k); if (k != i) { l.v.setText(l.text.isEmpty() ? "♪" : l.text); l.v.setTextColor(k < i ? 0xA6FFFFFF : 0x59FFFFFF); } }
            lyLast = i; lySig = "";
            if (free) follow(i);
        }
        if (i < 0) return;
        Line l = ly.get(i);
        if (l.text.isEmpty()) { l.v.setTextColor(Color.WHITE); return; }
        if (!prefs.getBoolean("lyWords", true)) { if (!"line".equals(lySig)) { lySig = "line"; l.v.setText(l.text); l.v.setTextColor(Color.WHITE); } return; }
        double tw = t + 0.15;
        StringBuilder sig = new StringBuilder();
        int[] state = new int[l.ws.length];
        for (int k = 0; k < l.ws.length; k++) { state[k] = tw >= l.we[k] ? 100 : tw <= l.ws[k] ? 0 : (int) ((tw - l.ws[k]) / (l.we[k] - l.ws[k]) * 10) * 10; sig.append(state[k]).append(','); }
        if (sig.toString().equals(lySig)) return;
        lySig = sig.toString();
        SpannableString s = new SpannableString(l.text);
        for (int k = 0; k < state.length; k++) {
            int a = Math.round(0x66 + (0xFF - 0x66) * state[k] / 100f);
            s.setSpan(new ForegroundColorSpan((a << 24) | 0x00FFFFFF), l.wa[k], Math.min(l.text.length(), l.wb[k]), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        l.v.setTextColor(Color.WHITE);
        l.v.setText(s);
    } };

    // ═════════ equalizer (beta): the same 10 bands and presets as on Windows ═════════
    static final String[] EQ_BANDS = {"32", "64", "125", "250", "500", "1K", "2K", "4K", "8K", "16K"};
    static final int[] EQ_HZ = {32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    static final String[] EQ_NAMES = {"Ровно", "Бас", "Сильный бас", "Вокал", "Рок", "Электроника", "Хип-хоп", "Акустика", "Поп", "Ночью тихо", "Высокие"};
    static final double[][] EQ_VALS = {
        {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, {5, 4.5, 3.5, 2, 0.5, 0, 0, 0, 0, 0}, {8, 7, 5.5, 3, 1, -0.5, -1, -1, -0.5, 0},
        {-2, -1.5, -0.5, 1, 3, 3.5, 3, 1.5, 0.5, -0.5}, {4.5, 3.5, 2, 0.5, -1, -0.5, 1, 2.5, 3.5, 4}, {5, 4, 1.5, 0, -1.5, 1, 0.5, 1.5, 4, 5},
        {5.5, 4.5, 2, 3, -0.5, -0.5, 1, 0, 2, 3}, {3, 3, 2.5, 1, 1.5, 1.5, 2.5, 3, 2.5, 1.5}, {-1, -0.5, 0, 2, 3.5, 3.5, 2, 0, -0.5, -1},
        {2, 1.5, 1, 0, -1, -1.5, -1, 0, 1, 1.5}, {-1, -1, -0.5, 0, 0.5, 1.5, 3, 4.5, 5.5, 6}};
    double[] eqGains() {
        double[] g = new double[10];
        try { JSONArray a = new JSONArray(prefs.getString("eqGains", "[]")); for (int i = 0; i < 10 && i < a.length(); i++) g[i] = a.optDouble(i, 0); } catch (Exception ignored) {}
        return g;
    }
    void saveGains(double[] g) { JSONArray a = new JSONArray(); for (double x : g) { try { a.put(Math.round(x * 10) / 10.0); } catch (Exception ignored) {} } prefs.edit().putString("eqGains", a.toString()).apply(); }
    android.media.audiofx.Equalizer localEq;
    /** YouTube Music: Web Audio filters in the hidden page; files: Android's own equalizer on the player's audio session. */
    void applyEq() {
        boolean on = prefs.getBoolean("eqOn", false); double[] g = eqGains();
        StringBuilder arr = new StringBuilder(); for (int i = 0; i < 10; i++) { if (i > 0) arr.append(','); arr.append(g[i]); }
        if (engine != null && engine.yt != null) engine.yt.evaluateJavascript("window.__ypEq && window.__ypEq(" + on + ",[" + arr + "])", null);
        applyLocalEq(P.mp, on, g);
    }
    void applyLocalEq(android.media.MediaPlayer mp, boolean on, double[] g) {
        try {
            if (mp == null) { if (localEq != null) { localEq.release(); localEq = null; } return; }
            if (localEq == null) localEq = new android.media.audiofx.Equalizer(0, mp.getAudioSessionId());
            localEq.setEnabled(on);
            short n = localEq.getNumberOfBands(); short[] range = localEq.getBandLevelRange();
            for (short b = 0; b < n; b++) {
                int hz = Math.max(1, localEq.getCenterFreq(b) / 1000); int best = 0;
                for (int i = 1; i < 10; i++) if (Math.abs(Math.log(EQ_HZ[i]) - Math.log(hz)) < Math.abs(Math.log(EQ_HZ[best]) - Math.log(hz))) best = i;
                localEq.setBandLevel(b, (short) Math.max(range[0], Math.min(range[1], g[best] * 100)));
            }
        } catch (Throwable ignored) {}
    }
    /** Called by the player when it opens a file: a new audio session needs its own equalizer. */
    void onLocalPlayer(android.media.MediaPlayer mp) { if (localEq != null) { try { localEq.release(); } catch (Throwable ignored) {} localEq = null; } if (prefs.getBoolean("eqOn", false)) applyLocalEq(mp, true, eqGains()); }
    /** A vertical slider for one band (-12 … +12 dB). */
    final class EqBar extends View {
        double v; final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); Runnable onChange;
        EqBar(double v0) { super(MainActivity.this); v = v0; }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), pad = Ui.dp(12), cx = w / 2f, track = Ui.dp(4);
            float y0 = pad, y1 = h - pad, mid = (y0 + y1) / 2f, y = (float) (mid - v / 12.0 * (y1 - y0) / 2);
            p.setColor(0x33FFFFFF); c.drawRoundRect(cx - track / 2, y0, cx + track / 2, y1, track, track, p);
            p.setColor(0x55FFFFFF); c.drawRect(cx - Ui.dp(7), mid - 1, cx + Ui.dp(7), mid + 1, p);
            p.setColor(Ui.ACCENT); c.drawRoundRect(cx - track / 2, Math.min(y, mid), cx + track / 2, Math.max(y, mid), track, track, p);
            p.setColor(Color.WHITE); c.drawCircle(cx, y, Ui.dp(10), p);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            getParent().requestDisallowInterceptTouchEvent(true);
            float pad = Ui.dp(12), h = getHeight(), mid = h / 2f;
            double nv = (mid - e.getY()) / ((h - 2 * pad) / 2f) * 12; nv = Math.round(Math.max(-12, Math.min(12, nv)) * 2) / 2.0;
            if (nv != v) { v = nv; invalidate(); if (onChange != null) onChange.run(); }
            return true;
        }
    }
    void openEqualizer() {
        final Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        final LinearLayout c = Ui.col(); c.setPadding(Ui.dp(20), insetTop + Ui.dp(16), Ui.dp(20), insetBottom + Ui.dp(20));
        c.setBackground(Ui.appBg(dom));
        final double[] g = eqGains(); final EqBar[] bars = new EqBar[10]; final TextView[] vals = new TextView[10];
        LinearLayout head = Ui.row(Gravity.CENTER_VERTICAL);
        TextView t = Ui.line("Эквалайзер", 24, Ui.TEXT, true); t.setTypeface(Ui.headFace()); head.addView(t, Ui.lpw(1));
        final boolean[] on = {prefs.getBoolean("eqOn", false)};
        final TextView sw = Ui.pill(on[0] ? "Включён" : "Выключен", on[0], null); head.addView(sw);
        head.addView(Ui.iconButton("close", 44, 22, Ui.TEXT, 0, d::dismiss));
        c.addView(head);
        TextView note = Ui.text("Работает для YouTube Music и ваших файлов. Плеер SoundCloud закрыт — его звук не обработать.", 12.5f, Ui.MUTED, false); note.setPadding(0, Ui.dp(8), 0, Ui.dp(14)); c.addView(note);
        final LinearLayout presets = Ui.row(Gravity.CENTER_VERTICAL);
        HorizontalScrollView ps = new HorizontalScrollView(this); ps.setHorizontalScrollBarEnabled(false); ps.addView(presets); c.addView(ps);
        final Runnable[] paintPresets = new Runnable[1];
        final Runnable paintSw = () -> { sw.setText(on[0] ? "Включён" : "Выключен"); sw.setTextColor(on[0] ? Ui.onAccent() : Ui.TEXT); sw.setBackground(Ui.ripple(Ui.button(on[0], Ui.ACCENT), true)); };
        Ui.clickable(sw, () -> { on[0] = !on[0]; prefs.edit().putBoolean("eqOn", on[0]).apply(); paintSw.run(); applyEq(); });
        LinearLayout sl = Ui.row(Gravity.CENTER); LinearLayout.LayoutParams sll = new LinearLayout.LayoutParams(Ui.MATCH, 0, 1); sll.topMargin = Ui.dp(16);
        for (int i = 0; i < 10; i++) {
            final int k = i;
            LinearLayout col = Ui.col(); col.setGravity(Gravity.CENTER_HORIZONTAL);
            vals[i] = Ui.line((g[i] > 0 ? "+" : "") + fmtDb(g[i]), 11, Ui.TEXT, true); vals[i].setGravity(Gravity.CENTER); col.addView(vals[i], new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            bars[i] = new EqBar(g[i]); col.addView(bars[i], new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
            TextView lb = Ui.line(EQ_BANDS[i], 11, Ui.MUTED, false); lb.setGravity(Gravity.CENTER); col.addView(lb, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            bars[i].onChange = () -> {
                g[k] = bars[k].v; vals[k].setText((g[k] > 0 ? "+" : "") + fmtDb(g[k])); saveGains(g);
                prefs.edit().putString("eqPreset", "Свой").apply();
                if (!on[0]) { on[0] = true; prefs.edit().putBoolean("eqOn", true).apply(); paintSw.run(); }
                applyEq(); paintPresets[0].run();
            };
            sl.addView(col, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        }
        c.addView(sl, sll);
        paintPresets[0] = () -> {
            presets.removeAllViews(); String sel = prefs.getString("eqPreset", "Ровно");
            for (int i = 0; i < EQ_NAMES.length; i++) {
                final int k = i; TextView ch = Ui.chip(EQ_NAMES[i], EQ_NAMES[i].equals(sel));
                Ui.clickable(ch, () -> {
                    for (int j = 0; j < 10; j++) { g[j] = EQ_VALS[k][j]; bars[j].v = g[j]; bars[j].invalidate(); vals[j].setText((g[j] > 0 ? "+" : "") + fmtDb(g[j])); }
                    saveGains(g); prefs.edit().putString("eqPreset", EQ_NAMES[k]).apply();
                    if (!on[0] && k != 0) { on[0] = true; prefs.edit().putBoolean("eqOn", true).apply(); paintSw.run(); }
                    applyEq(); paintPresets[0].run();
                });
                presets.addView(ch);
            }
            if ("Свой".equals(sel)) presets.addView(Ui.chip("Свой", true));
        };
        paintPresets[0].run();
        d.setContentView(c);
        d.setOnDismissListener(x -> { if ("settings".equals(tab) && stack.size() == 1) showTab("settings"); });
        d.show();
        if (d.getWindow() != null) { d.getWindow().setStatusBarColor(Color.TRANSPARENT); d.getWindow().setNavigationBarColor(Ui.BG); d.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN); }
    }
    static String fmtDb(double v) { return v == Math.floor(v) ? String.valueOf((int) v) : String.valueOf(v); }

    // ═════════ video behind the player (beta), like the clip background on Windows ═════════
    WebView clipView; FrameLayout clipHost; String clipFor = "", clipId = null, lastClipId = null, lastClipFor = null; boolean clipReady, clipPlaying; long clipSync = 0;
    static final String CLIP_HTML = "<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p,iframe{position:fixed;left:50%;top:50%;width:178vh!important;height:100vh!important;transform:translate(-50%,-50%) scale(1.15);border:0;pointer-events:none}</style></head><body><div id='p'></div><script>"
        + "function send(o){try{YP.post(JSON.stringify(o));}catch(e){}}var pl=null,want=null;"
        + "function onYouTubeIframeAPIReady(){send({ev:'ready'});if(want)loadClip(want[0],want[1]);}"
        + "window.loadClip=function(id,t){if(!window.YT||!YT.Player){want=[id,t];return;}if(pl&&pl.loadVideoById){pl.loadVideoById({videoId:id,startSeconds:t});pl.mute();return;}"
        + "pl=new YT.Player('p',{videoId:id,playerVars:{autoplay:1,mute:1,controls:0,disablekb:1,fs:0,iv_load_policy:3,modestbranding:1,rel:0,playsinline:1,start:Math.floor(t)},"
        + "events:{onReady:function(e){e.target.mute();e.target.setVolume(0);e.target.playVideo();},onStateChange:function(e){if(e.data===1)send({ev:'playing'});},onError:function(){send({ev:'error'});}}});};"
        + "window.syncClip=function(t,playing){if(!pl||!pl.getCurrentTime)return;try{if(!pl.isMuted())pl.mute();pl.setVolume(0);}catch(e){}if(Math.abs(pl.getCurrentTime()-t)>1.5)pl.seekTo(t,true);var s=pl.getPlayerState();if(playing&&s!==1)pl.playVideo();if(!playing&&s===1)pl.pauseVideo();};"
        + "window.stopClip=function(){if(pl&&pl.stopVideo)pl.stopVideo();};"
        + "</script><script src='https://www.youtube.com/iframe_api'></script></body></html>";
    void checkClip() {
        final Track t = P.cur;
        if (!npOpen || t == null || !"yt".equals(t.src) || !prefs.getBoolean("clipBg", false) || landscapeNP) { stopClip(); clipFor = ""; return; }
        if (t.key().equals(clipFor)) return;
        clipFor = t.key();
        stopClip();
        engine.eng("clip", r -> {
            if (P.cur == null || !t.key().equals(P.cur.key()) || !npOpen) return;
            String id = r.optString("clip", "");
            if (!id.isEmpty()) { startClip(t, id); return; }
            // no clip linked to the song: look for the official video, like on Windows
            final String base = norm(t.title.replaceAll("\\s*[(\\[].*$", "")), artist = norm(t.artist.split(",| и | & | feat")[0]);
            engine.eng("search", s -> {
                if (P.cur == null || !t.key().equals(P.cur.key()) || !npOpen) return;
                JSONArray a = s.optJSONArray("tracks"); String hit = "", any = "";
                Pattern bad = Pattern.compile("(?i)lyric|текст|karaoke|караоке|visuali|audio|slowed|sped|reverb|8d|nightcore|cover|live|концерт");
                if (a != null) for (int i = 0; i < a.length(); i++) {
                    Track x = Track.from(a.optJSONObject(i), "yt");
                    if (!"video".equals(x.kind) || x.videoId == null || base.length() < 2 || !norm(x.title).contains(base) || (!artist.isEmpty() && !norm(x.artist + x.title).contains(artist)) || bad.matcher(x.title).find()) continue;
                    if (any.isEmpty()) any = x.videoId;
                    if (hit.isEmpty() && Pattern.compile("(?i)official|video|клип").matcher(x.title).find()) hit = x.videoId;
                }
                String pick = hit.isEmpty() ? any : hit;
                if (!pick.isEmpty()) startClip(t, pick);
            }, "q", t.title + " " + t.artist.split(",| и | & ")[0] + " official video", "low", true);
        }, "videoId", t.videoId);
    }
    static String norm(String s) { return s == null ? "" : s.toLowerCase().replaceAll("[^\\p{L}\\p{N}]+", ""); }
    void startClip(Track t, final String id) {
        if (id.equals(lastClipId) && !t.key().equals(lastClipFor)) return;   // never carry one clip over to another track
        lastClipId = id; lastClipFor = t.key(); clipId = id; clipPlaying = false;
        ensureClipView();
        final String js = "window.loadClip && loadClip(" + JSONObject.quote(id) + "," + (int) P.time + ")";
        if (clipReady) clipView.evaluateJavascript(js, null); else Ui.main.postDelayed(() -> { if (clipView != null && id.equals(clipId)) clipView.evaluateJavascript(js, null); }, 1800);
    }
    void ensureClipView() {
        if (clipView != null) return;
        clipHost = new FrameLayout(this); clipHost.setAlpha(0f);
        clipView = new WebView(this); Engine.setup(clipView);
        clipView.setWebViewClient(new SafeClient() { @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail dd) { clipView = null; clipReady = false; if (clipHost != null && clipHost.getParent() instanceof ViewGroup) ((ViewGroup) clipHost.getParent()).removeView(clipHost); clipHost = null; return super.onRenderProcessGone(v, dd); } });
        clipView.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface public void post(final String raw) {
                Ui.main.post(() -> {
                    try {
                        String ev = new JSONObject(raw).optString("ev");
                        if ("ready".equals(ev)) clipReady = true;
                        else if ("playing".equals(ev) && !clipPlaying && clipId != null && clipHost != null) { clipPlaying = true; clipHost.animate().alpha(1f).setDuration(900).start(); }
                        else if ("error".equals(ev)) stopClip();
                    } catch (Exception ignored) {}
                });
            }
        }, "YP");
        clipHost.addView(clipView, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        View dim = new View(this); dim.setBackgroundColor(0x8C000000); clipHost.addView(dim, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        npBox.addView(clipHost, 2, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));   // over the cover colours, under the controls
        clipView.loadDataWithBaseURL("https://youplay.app/", CLIP_HTML, "text/html", "utf-8", null);
    }
    void stopClip() {
        clipPlaying = false; clipId = null;
        if (clipHost != null) clipHost.animate().alpha(0f).setDuration(300).start();
        if (clipView != null) clipView.evaluateJavascript("window.stopClip && stopClip()", null);
    }
    void syncClip() {
        if (clipView == null || clipId == null || System.currentTimeMillis() - clipSync < 2000) return;
        clipSync = System.currentTimeMillis();
        clipView.evaluateJavascript("window.syncClip && syncClip(" + String.format(java.util.Locale.US, "%.1f", P.time) + "," + P.playing + ")", null);
    }
    /** The clip WebView goes away with the player UI (theme change / rotation). */
    void dropClip() { if (clipView != null) { try { clipView.destroy(); } catch (Exception ignored) {} } clipView = null; clipHost = null; clipReady = false; clipFor = ""; clipId = null; lastClipId = null; }

    // ═════════ "like on Windows" when the phone is turned (beta) ═════════
    boolean land() { return prefs.getBoolean("desktopLand", false) && getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE; }
    void applyOrientation() {
        setRequestedOrientation(prefs.getBoolean("desktopLand", false) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }
    boolean wasLand = false;
    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        boolean l = land();
        if (l != wasLand) { wasLand = l; buildUi(); }
    }

    // ═════════ toast, keyboard ═════════
    void toast(String s) {
        final TextView t = Ui.text(s, 14, 0xFF111111, true);
        t.setPadding(Ui.dp(18), Ui.dp(13), Ui.dp(18), Ui.dp(13)); t.setBackground(Ui.round(0xF5FFFFFF, Ui.RC + 4)); t.setElevation(Ui.dp(6));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); lp.bottomMargin = insetBottom + Ui.dp(npOpen ? 40 : 140); lp.leftMargin = lp.rightMargin = Ui.dp(24);
        toastBox.removeAllViews(); toastBox.addView(t, lp);
        t.setAlpha(0f); t.setTranslationY(Ui.dp(12)); t.animate().alpha(1f).translationY(0).setDuration(180).start();
        Ui.main.postDelayed(() -> t.animate().alpha(0f).setDuration(200).withEndAction(() -> toastBox.removeView(t)).start(), 2400);
    }
    void hideKeyboard() { View f = getCurrentFocus(); if (f != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0); }
    void showKeyboard(View v) { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(v, InputMethodManager.SHOW_IMPLICIT); }

    // ═════════ internet ═════════
    void watchNetwork() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            online = isOnline();
            cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) { Ui.main.postDelayed(() -> { boolean was = online; online = true; if (!was) { toast("Интернет снова есть"); if (!engine.ready) engine.yt.reload(); paintHome(cached("home")); } }, 600); }
                @Override public void onLost(Network n) { Ui.main.post(() -> { online = isOnline(); if (!online) paintHome(cached("home")); }); }
            });
        } catch (Exception ignored) {}
    }
    boolean isOnline() {
        try { ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE); Network n = cm.getActiveNetwork(); NetworkCapabilities c = n == null ? null : cm.getNetworkCapabilities(n); return c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET); }
        catch (Exception e) { return true; }
    }

    // ═════════ updates (GitHub release with YouPlay-Android-<version>.apk) ═════════
    String updState = "idle", updTag = null, updUrl = null; int updPercent = 0; long updDownload = -1; TextView updLine; boolean updAsked = false;
    String updText() { switch (updState) { case "checking": return "Проверяю обновления…"; case "none": return "У вас последняя версия ✓"; case "available": return "Вышла версия " + updTag; case "downloading": return "Скачиваю… " + updPercent + "%"; case "installing": return "Устанавливаю…"; case "error": return "Не удалось проверить обновления"; default: return "Обновления проверяются при запуске"; } }
    void paintUpd() { if (updLine != null) updLine.setText(updText()); }
    void checkUpdate() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + REPO + "/releases").openConnection();
            c.setRequestProperty("User-Agent", "YouPlay-Android"); c.setRequestProperty("Accept", "application/vnd.github+json");
            InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            JSONArray rels = new JSONArray(out.toString("UTF-8"));
            updState = "none";
            for (int i = 0; i < rels.length(); i++) {
                JSONObject r = rels.getJSONObject(i); if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue;
                JSONArray as = r.optJSONArray("assets"); String apk = null;
                for (int k = 0; as != null && k < as.length(); k++) { String u = as.getJSONObject(k).optString("browser_download_url"); if (u.matches("https://.*/YouPlay-Android-[^/]*\\.apk")) apk = u; }
                if (apk == null) continue;
                String tag = r.optString("tag_name").replaceFirst("^v", "");
                if (newer(tag, BuildConfig.VERSION)) { updTag = tag; updUrl = apk; updState = "available"; }
                break;
            }
        } catch (Exception e) { updState = "error"; }
        Ui.main.post(() -> { paintUpd(); if ("available".equals(updState) && !updAsked) { updAsked = true; askUpdate(); } });
    }
    static boolean newer(String a, String b) {
        try { String[] x = a.split("\\."), y = b.split("\\."); for (int i = 0; i < Math.max(x.length, y.length); i++) { int p = i < x.length ? Integer.parseInt(x[i]) : 0, q = i < y.length ? Integer.parseInt(y[i]) : 0; if (p != q) return p > q; } }
        catch (Exception ignored) {}
        return false;
    }
    void askUpdate() {
        LinearLayout c = Ui.col();
        c.addView(Ui.icon("update", 34, Ui.ACCENT));
        TextView h = Ui.text("Вышло обновление YouPlay", 21, Ui.TEXT, true); h.setPadding(0, Ui.dp(12), 0, Ui.dp(6)); c.addView(h);
        c.addView(Ui.text("Версия " + updTag + " (у вас " + BuildConfig.VERSION + "). Вход и плейлисты сохранятся.", 14, Ui.MUTED, false));
        final Dialog[] d = new Dialog[1];
        LinearLayout r = Ui.row(Gravity.END); r.setPadding(0, Ui.dp(18), 0, 0);
        r.addView(Ui.pill("Позже", false, () -> d[0].dismiss())); r.addView(Ui.space(10, 1));
        r.addView(Ui.pill("Обновить", true, () -> { d[0].dismiss(); updateNow(); }));
        c.addView(r);
        d[0] = sheet(c);
    }
    void updateNow() {
        if (updUrl == null) return;
        final DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
        updDownload = dm.enqueue(new DownloadManager.Request(Uri.parse(updUrl)).setTitle("YouPlay " + updTag).setMimeType("application/vnd.android.package-archive")
            .setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "YouPlay-" + updTag + ".apk").setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE));
        updState = "downloading"; updPercent = 0; paintUpd(); toast("Скачиваю обновление…");
        Ui.main.postDelayed(new Runnable() { public void run() {
            try (Cursor cur = dm.query(new DownloadManager.Query().setFilterById(updDownload))) {
                if (cur != null && cur.moveToFirst()) {
                    int st = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    long done = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)), total = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    if (total > 0) { updPercent = (int) (done * 100 / total); paintUpd(); }
                    if (st == DownloadManager.STATUS_SUCCESSFUL) { updState = "installing"; paintUpd(); startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(dm.getUriForDownloadedFile(updDownload), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK)); return; }
                    if (st == DownloadManager.STATUS_FAILED) { updState = "error"; paintUpd(); return; }
                }
            } catch (Exception e) { updState = "error"; paintUpd(); return; }
            Ui.main.postDelayed(this, 500);
        } }, 500);
    }

    String readAsset(String n) {
        try (InputStream in = getAssets().open(n)) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[65536]; int k; while ((k = in.read(b)) > 0) o.write(b, 0, k); return o.toString("UTF-8"); }
        catch (Exception e) { return ""; }
    }
    /** Media notification / lock screen buttons. */
    static void media(String op) { final MainActivity a = current; if (a != null) Ui.main.post(() -> a.P.cmd(op)); }
    static void mediaSeek(double sec) { final MainActivity a = current; if (a != null) Ui.main.post(() -> { a.P.seek(sec); a.lyLast = -2; a.mediaPos = -99; a.onState(); }); }
    @Override protected void onPause() { super.onPause(); CookieManager.getInstance().flush(); }
    @Override protected void onDestroy() { if (current == this) current = null; super.onDestroy(); }
}
