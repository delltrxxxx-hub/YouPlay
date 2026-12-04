package com.youplay.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Colours (themes), sizes, small view builders and an image loader for the native YouPlay interface. */
final class Ui {
    static Context ctx;
    static float density = 3;
    // colours of the current theme
    static int BG, SURF, S2, S3, TEXT, MUTED, FAINT, NAV, FIELD, FIELD_TEXT, ACCENT;
    static float RC, RCOVER;          // corner radius of cards and of covers (dp)
    static boolean PILL_NAV, BLUR_NP; // a pill behind the active tab; blurred cover behind the player instead of a colour
    static String THEME = "spotify";
    static final int YT = 0xFFFF4E45, SC = 0xFFFF7A1A, LOCAL = 0xFF2BC48A;
    static final Handler main = new Handler(Looper.getMainLooper());

    /** id, name, description */
    static final String[][] THEMES = {
        {"spotify", "Spotify-стиль", "Чёрный, зелёный акцент, плеер в цвет обложки"},
        {"glass", "Liquid Glass", "Стекло и размытие, плавающее меню, всё в цвет обложки"},
        {"aero", "Windows 7", "Aero: глянцевое стекло, панель задач, кнопка-шар"},
        {"holo", "Android 4", "Holo: чёрный и голубой, вкладки сверху, строгие формы"},
        {"classic", "YouPlay", "Тёплый, мягкие формы, размытая обложка"},
        {"midnight", "Полночь", "Глубокий синий, плеер в цвет обложки"},
        {"amoled", "AMOLED", "Чистый чёрный — бережёт батарею"},
    };
    static int defaultAccent(String id) {
        switch (id) { case "classic": return 0xFFFF5A36; case "midnight": return 0xFF4A7DFF; case "amoled": return 0xFFFF3D6E; case "glass": return 0xFFFFFFFF; case "aero": return 0xFF3FA9F5; case "holo": return 0xFF33B5E5; default: return 0xFF1ED760; }
    }
    static int previewBg(String id) { switch (id) { case "classic": return 0xFF1C1512; case "midnight": return 0xFF141925; case "amoled": return 0xFF000000; case "glass": return 0xFF2B2F45; case "aero": return 0xFF16466E; case "holo": return 0xFF101010; default: return 0xFF121212; } }

    // ── the look of a theme beyond its colours ──
    /** flat (Spotify, YouPlay, Midnight, AMOLED), glass (Liquid Glass), aero (Windows 7), holo (Android 4) */
    static String STYLE = "flat";
    /** bar: a bar at the bottom; float: a floating glass capsule; taskbar: a Windows 7 taskbar; top: Holo tabs under the status bar */
    static String NAV_MODE = "bar";
    static boolean glass() { return "glass".equals(STYLE); }
    static boolean aero() { return "aero".equals(STYLE); }
    static boolean holo() { return "holo".equals(STYLE); }
    /** A card / panel. */
    static Drawable card(float r) {
        if (glass()) { GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x2EFFFFFF, 0x14FFFFFF}); g.setCornerRadius(dp(r)); g.setStroke(dp(1), 0x38FFFFFF); return g; }
        if (aero()) {
            GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x55FFFFFF, 0x22FFFFFF, 0x18FFFFFF}); base.setCornerRadius(dp(Math.min(r, 6))); base.setStroke(dp(1), 0x70FFFFFF);
            GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x30FFFFFF, 0x00FFFFFF}); float k = dp(Math.min(r, 6)); gloss.setCornerRadii(new float[]{k, k, k, k, 0, 0, 0, 0});
            android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new Drawable[]{base, gloss});
            l.setLayerInsetBottom(1, dp(18)); l.setLayerInset(1, dp(1), dp(1), dp(1), dp(18));
            return l;
        }
        if (holo()) { GradientDrawable g = new GradientDrawable(); g.setColor(SURF); g.setCornerRadius(dp(2)); return g; }
        return round(SURF, r);
    }
    /** The background behind every screen; Liquid Glass follows the colour of the cover. */
    static Drawable appBg(int dom) {
        if (glass()) return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{shade(dom, 0.42f, 0.35f, 0.8f), shade(dom, 0.20f, 0.3f, 0.7f), 0xFF0A0A12});
        if (aero()) return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF2E7DB8, 0xFF16466E, 0xFF0A2440, 0xFF061629});
        return new ColorDrawable(BG);
    }
    /** Typeface for headings: Holo used thin Roboto, Windows 7 a regular Segoe-like face. */
    static Typeface headFace() { return holo() ? Typeface.create("sans-serif-light", Typeface.NORMAL) : aero() ? Typeface.create("sans-serif", Typeface.NORMAL) : Typeface.create("sans-serif", Typeface.BOLD); }
    /** The big round play button of the player. */
    static Drawable playOrb() {
        if (aero()) {   // the glassy blue orb of Windows Media Player
            GradientDrawable o = new GradientDrawable(); o.setShape(GradientDrawable.OVAL); o.setGradientType(GradientDrawable.RADIAL_GRADIENT); o.setGradientRadius(dp(46)); o.setGradientCenter(0.5f, 0.75f);
            o.setColors(new int[]{0xFF7FD0FF, 0xFF1F78C8, 0xFF0B3C78}); o.setStroke(dp(2), 0xAAE6F4FF);
            GradientDrawable gl = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xCCFFFFFF, 0x10FFFFFF}); gl.setShape(GradientDrawable.OVAL);
            android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new Drawable[]{o, gl}); l.setLayerInset(1, dp(10), dp(4), dp(10), dp(36));
            return l;
        }
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL);
        if (glass()) { g.setColor(0x40FFFFFF); g.setStroke(dp(1), 0x66FFFFFF); }
        else if (holo()) { g.setColor(Color.TRANSPARENT); g.setStroke(dp(2), ACCENT); }
        else g.setColor(TEXT);
        return g;
    }
    static int playIcon() { return glass() || aero() || holo() ? Color.WHITE : 0xFF000000; }
    static void theme(String id, int accent) {
        THEME = id; STYLE = "flat"; NAV_MODE = "bar";
        switch (id) {
            case "glass":
                BG = 0xFF0E0F18; SURF = 0x26FFFFFF; S2 = 0x22FFFFFF; S3 = 0x33FFFFFF; TEXT = 0xFFFFFFFF; MUTED = 0xCCFFFFFF; FAINT = 0x88FFFFFF;
                NAV = 0x00000000; FIELD = 0x26FFFFFF; FIELD_TEXT = TEXT; RC = 22; RCOVER = 16; PILL_NAV = true; BLUR_NP = true; STYLE = "glass"; NAV_MODE = "float"; break;
            case "aero":
                BG = 0xFF0B2A4A; SURF = 0x33FFFFFF; S2 = 0x2AFFFFFF; S3 = 0x44FFFFFF; TEXT = 0xFFFFFFFF; MUTED = 0xDDE3F1FF; FAINT = 0x99C8DCF0;
                NAV = 0xFF0A1A2C; FIELD = 0xF2FFFFFF; FIELD_TEXT = 0xFF1A1A1A; RC = 5; RCOVER = 3; PILL_NAV = false; BLUR_NP = true; STYLE = "aero"; NAV_MODE = "taskbar"; break;
            case "holo":
                BG = 0xFF000000; SURF = 0xFF1B1B1B; S2 = 0xFF262626; S3 = 0xFF333333; TEXT = 0xFFF2F2F2; MUTED = 0xFF9E9E9E; FAINT = 0xFF5E5E5E;
                NAV = 0xFF000000; FIELD = 0xFF1B1B1B; FIELD_TEXT = TEXT; RC = 2; RCOVER = 0; PILL_NAV = false; BLUR_NP = false; STYLE = "holo"; NAV_MODE = "top"; break;
            case "classic":
                BG = 0xFF120D0B; SURF = 0xFF1C1512; S2 = 0xFF2A221E; S3 = 0xFF3A302B; TEXT = 0xFFF4EEEA; MUTED = 0xFFA79B94; FAINT = 0xFF6E625C;
                NAV = BG; FIELD = S2; FIELD_TEXT = TEXT; RC = 16; RCOVER = 12; PILL_NAV = true; BLUR_NP = true; break;
            case "midnight":
                BG = 0xFF0B0E14; SURF = 0xFF141925; S2 = 0xFF1E2433; S3 = 0xFF2C3446; TEXT = 0xFFEEF2F8; MUTED = 0xFF99A3B5; FAINT = 0xFF5F6878;
                NAV = 0xFF080A0F; FIELD = S2; FIELD_TEXT = TEXT; RC = 12; RCOVER = 8; PILL_NAV = true; BLUR_NP = false; break;
            case "amoled":
                BG = 0xFF000000; SURF = 0xFF0E0E0E; S2 = 0xFF1A1A1A; S3 = 0xFF2A2A2A; TEXT = 0xFFFFFFFF; MUTED = 0xFFA0A0A0; FAINT = 0xFF606060;
                NAV = 0xFF000000; FIELD = S2; FIELD_TEXT = TEXT; RC = 10; RCOVER = 6; PILL_NAV = false; BLUR_NP = false; break;
            default:
                THEME = "spotify";
                BG = 0xFF121212; SURF = 0xFF1F1F1F; S2 = 0xFF2A2A2A; S3 = 0xFF3E3E3E; TEXT = 0xFFFFFFFF; MUTED = 0xFFB3B3B3; FAINT = 0xFF727272;
                NAV = 0xFF000000; FIELD = 0xFFFFFFFF; FIELD_TEXT = 0xFF121212; RC = 6; RCOVER = 4; PILL_NAV = false; BLUR_NP = false; break;
        }
        ACCENT = accent == 0 ? defaultAccent(THEME) : accent;
    }
    /** Text / icon colour that reads well on the accent colour. */
    static int onAccent() { return lum(ACCENT) > 150 ? 0xFF000000 : 0xFFFFFFFF; }
    static int lum(int c) { return (int) (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)); }
    static int alpha(int c, int a) { return (c & 0x00FFFFFF) | (a << 24); }
    static int shade(int c, float v, float sMin, float sMax) { float[] h = new float[3]; Color.colorToHSV(c, h); h[1] = Math.max(sMin, Math.min(sMax, h[1])); h[2] = v; return Color.HSVToColor(h); }

    static void init(Context c) { ctx = c; density = c.getResources().getDisplayMetrics().density; diskDir = new File(c.getCacheDir(), "img"); diskDir.mkdirs(); }
    static int dp(float v) { return Math.round(v * density); }

    static GradientDrawable round(int color, float radiusDp) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radiusDp)); return g; }
    static Drawable ripple(Drawable content, boolean bounded) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, bounded ? (content != null ? content : new ColorDrawable(Color.WHITE)) : null);
    }
    static void clickable(View v, Runnable r) { v.setClickable(true); v.setFocusable(true); v.setOnClickListener(x -> r.run()); }

    static TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }
    static TextView line(String s, float sp, int color, boolean bold) { TextView t = text(s, sp, color, bold); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); return t; }
    static TextView lines(String s, float sp, int color, boolean bold, int max) { TextView t = text(s, sp, color, bold); t.setMaxLines(max); t.setEllipsize(TextUtils.TruncateAt.END); return t; }

    static int iconId(String name) { return ctx.getResources().getIdentifier("i_" + name.toLowerCase(), "drawable", ctx.getPackageName()); }
    static ImageView icon(String name, int sizeDp, int color) {
        ImageView v = new ImageView(ctx);
        int id = iconId(name); if (id != 0) v.setImageResource(id);
        v.setImageTintList(ColorStateList.valueOf(color));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }
    static void setIcon(ImageView v, String name, int color) { int id = iconId(name); if (id != 0) v.setImageResource(id); v.setImageTintList(ColorStateList.valueOf(color)); }

    /** Round icon button: a circle with an icon in the middle. */
    static FrameLayout iconButton(String name, int boxDp, int iconDp, int iconColor, int bg, Runnable onClick) {
        FrameLayout f = new FrameLayout(ctx);
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(bg);
        GradientDrawable mask = new GradientDrawable(); mask.setShape(GradientDrawable.OVAL); mask.setColor(Color.WHITE);
        f.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), bg == 0 ? null : g, mask));
        ImageView i = icon(name, iconDp, iconColor);
        f.addView(i, new FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(boxDp), dp(boxDp)));
        f.setTag(i);
        if (onClick != null) clickable(f, onClick);
        return f;
    }
    static ImageView iconOf(View button) { return (ImageView) button.getTag(); }

    /** Button background in the theme's style. */
    static Drawable button(boolean filled, int color) {
        if (aero()) {   // glossy Windows 7 button: light top half, darker bottom half, thin light border
            int top = filled ? lighten(color, 0.35f) : 0x66FFFFFF, bot = filled ? color : 0x26FFFFFF;
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bot}); g.setCornerRadius(dp(4)); g.setStroke(dp(1), filled ? 0xCCFFFFFF : 0x88FFFFFF);
            GradientDrawable gl = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x55FFFFFF, 0x18FFFFFF}); gl.setCornerRadii(new float[]{dp(4), dp(4), dp(4), dp(4), 0, 0, 0, 0});
            android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new Drawable[]{g, gl}); l.setLayerInset(1, dp(1), dp(1), dp(1), dp(20));
            return l;
        }
        if (holo()) { GradientDrawable g = round(filled ? color : 0xFF333333, 2); return g; }
        if (glass()) { GradientDrawable g = round(filled ? color : 0x26FFFFFF, 22); g.setStroke(dp(1), filled ? 0x00FFFFFF : 0x4DFFFFFF); return g; }
        GradientDrawable g = round(filled ? color : Color.TRANSPARENT, 22);
        if (!filled) g.setStroke(dp(1), alpha(TEXT, 0x70));
        return g;
    }
    static int lighten(int c, float k) { return Color.rgb(Math.min(255, (int) (Color.red(c) + (255 - Color.red(c)) * k)), Math.min(255, (int) (Color.green(c) + (255 - Color.green(c)) * k)), Math.min(255, (int) (Color.blue(c) + (255 - Color.blue(c)) * k))); }
    static TextView pill(String label, boolean filled, Runnable onClick) {
        TextView t = text(holo() ? label.toUpperCase() : label, holo() ? 13 : 14, filled ? onAccent() : TEXT, true);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(18), 0, dp(18), 0);
        t.setBackground(ripple(button(filled, ACCENT), true));
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        if (onClick != null) clickable(t, onClick);
        return t;
    }
    static TextView chip(String label, boolean on) {
        TextView t = text(label, 13.5f, on ? onAccent() : TEXT, false);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(14), 0, dp(14), 0);
        if (aero() || holo()) t.setBackground(ripple(button(on, ACCENT), true));
        else if (glass()) { GradientDrawable g = round(on ? ACCENT : 0x22FFFFFF, 16); if (!on) g.setStroke(dp(1), 0x38FFFFFF); t.setBackground(ripple(g, true)); }
        else t.setBackground(ripple(round(on ? ACCENT : S2, 16), true));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)); lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        return t;
    }
    static String srcLabel(String src) { return "sc".equals(src) ? "SoundCloud" : "local".equals(src) ? "Файл" : "YouTube"; }
    static int srcColor(String src) { return "sc".equals(src) ? SC : "local".equals(src) ? LOCAL : YT; }
    static TextView badge(String src) {
        TextView t = text(srcLabel(src), 9.5f, srcColor(src), true);
        paintBadge(t, srcLabel(src), srcColor(src));
        return t;
    }
    static void paintBadge(TextView t, String label, int c) {
        t.setText(label); t.setTextColor(c);
        t.setPadding(dp(5), dp(2), dp(5), dp(2));
        t.setBackground(round(alpha(c, 0x26), 4));
    }

    static ImageView cover(int sizeDp, float radiusDp) {
        ImageView v = new ImageView(ctx);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        v.setBackground(round(S2, Math.max(0, radiusDp)));
        clip(v, radiusDp);
        if (sizeDp > 0) v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }
    static void clip(View v, float radiusDp) {
        final float r = dp(radiusDp);
        v.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View view, Outline o) { if (r < 0) o.setOval(0, 0, view.getWidth(), view.getHeight()); else o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r); } });
        v.setClipToOutline(true);
    }
    static LinearLayout row(int gravity) { LinearLayout l = new LinearLayout(ctx); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(gravity); return l; }
    static LinearLayout col() { LinearLayout l = new LinearLayout(ctx); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static View space(int wDp, int hDp) { View v = new View(ctx); v.setLayoutParams(new LinearLayout.LayoutParams(dp(wDp), dp(hDp))); return v; }
    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lpw(float weight) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT); p.weight = weight; return p; }
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static String fmt(double s) { if (!(s > 0)) s = 0; int t = (int) Math.floor(s); return (t / 60) + ":" + String.format("%02d", t % 60); }

    // ── images: memory cache → disk cache → network ──
    interface Got { void on(Bitmap b); }
    static File diskDir;
    static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>((int) Math.min(Runtime.getRuntime().maxMemory() / 5, 96L * 1024 * 1024)) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    static final ExecutorService pool = Executors.newFixedThreadPool(6);
    static void load(final ImageView v, final String url, final int targetPx) { load(v, url, targetPx, null); }
    static void load(final ImageView v, final String url, final int targetPx, final Got got) {
        v.setTag(R_TAG, url);
        if (url == null || url.isEmpty()) { v.setImageDrawable(null); if (got != null) got.on(null); return; }
        Bitmap b = cache.get(url + "@" + targetPx);
        if (b != null) { v.setImageBitmap(b); if (got != null) got.on(b); return; }
        v.setImageDrawable(null);
        pool.execute(() -> {
            final Bitmap bm = fetchBitmap(url, targetPx);
            if (bm != null) cache.put(url + "@" + targetPx, bm);
            main.post(() -> {
                if (!url.equals(v.getTag(R_TAG))) return;
                if (bm != null) { v.setAlpha(0f); v.setImageBitmap(bm); v.animate().alpha(1f).setDuration(160).start(); }
                if (got != null) got.on(bm);
            });
        });
    }
    static final int R_TAG = 0x7f0f0001;
    static byte[] readAll(InputStream in) throws Exception { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n; while ((n = in.read(buf)) > 0) o.write(buf, 0, n); return o.toByteArray(); }
    static String hash(String s) { try { MessageDigest md = MessageDigest.getInstance("SHA-1"); StringBuilder b = new StringBuilder(); for (byte x : md.digest(s.getBytes("UTF-8"))) b.append(String.format("%02x", x)); return b.toString(); } catch (Exception e) { return String.valueOf(s.hashCode()); } }
    /** YouTube video pictures: the sharpest one there is, without black bars, cut to a square. */
    static Bitmap fetchBitmap(String url, int targetPx) {
        boolean yt = url.contains("i.ytimg.com/vi/");
        if (yt && targetPx > 300 && url.contains("/hqdefault.jpg")) { Bitmap b = fetchRaw(url.replace("/hqdefault.jpg", "/maxresdefault.jpg"), targetPx); if (b != null && b.getWidth() > 200) return ytSquare(b); }
        Bitmap b = fetchRaw(url, targetPx);
        return yt ? ytSquare(b) : b;
    }
    static Bitmap ytSquare(Bitmap b) {
        if (b == null) return null;
        try {
            int w = b.getWidth(), h = b.getHeight();
            if (Math.abs((float) w / h - 4f / 3f) < 0.05f) { int top = Math.round(h * 0.125f); b = Bitmap.createBitmap(b, 0, top, w, h - 2 * top); h = b.getHeight(); }
            int s = Math.min(w, h);
            return Bitmap.createBitmap(b, (w - s) / 2, (h - s) / 2, s, s);
        } catch (Exception e) { return b; }
    }
    static Bitmap fetchRaw(String url, int targetPx) {
        try {
            if (url.startsWith("content://") || url.startsWith("art:")) return MainActivity.current != null ? MainActivity.current.albumArt(url, targetPx) : null;
            byte[] data = null;
            File f = diskDir == null ? null : new File(diskDir, hash(url));
            if (f != null && f.exists() && f.length() > 0) { try (InputStream in = new java.io.FileInputStream(f)) { data = readAll(in); } catch (Exception ignored) { data = null; } }
            if (data == null) {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(15000);
                try (InputStream in = c.getInputStream()) { data = readAll(in); }
                if (f != null && data.length > 0) { try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); } catch (Exception ignored) {} }
            }
            BitmapFactory.Options op = new BitmapFactory.Options(); op.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, op);
            int s = 1; while (op.outWidth / (s * 2) >= targetPx && op.outHeight / (s * 2) >= targetPx) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options(); o2.inSampleSize = s;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o2);
        } catch (Exception e) { return null; }
    }
    /** Keeps the picture cache under ~250 MB (oldest files go first). */
    static void trimDisk() {
        try {
            File[] fs = diskDir.listFiles(); if (fs == null) return;
            long total = 0; for (File f : fs) total += f.length();
            if (total < 250L * 1024 * 1024) return;
            java.util.Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File f : fs) { if (total < 180L * 1024 * 1024) break; total -= f.length(); f.delete(); }
        } catch (Exception ignored) {}
    }

    /** The most characteristic colour of a cover (used for the player and page backgrounds). */
    static final Map<Bitmap, Integer> domCache = new HashMap<>();
    static int dominant(Bitmap b, int fallback) {
        if (b == null) return fallback;
        Integer known = domCache.get(b); if (known != null) return known;
        try {
            Bitmap s = Bitmap.createScaledBitmap(b, 24, 24, true);
            double[] w = new double[12], r = new double[12], g = new double[12], bl = new double[12];
            float[] hsv = new float[3];
            for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
                int p = s.getPixel(x, y); Color.colorToHSV(p, hsv);
                if (hsv[2] < 0.12f) continue;
                int bin = Math.min(11, (int) (hsv[0] / 30f));
                double k = hsv[1] * hsv[1] * (0.3 + hsv[2]) + 0.01;
                w[bin] += k; r[bin] += Color.red(p) * k; g[bin] += Color.green(p) * k; bl[bin] += Color.blue(p) * k;
            }
            int best = 0; for (int i = 1; i < 12; i++) if (w[i] > w[best]) best = i;
            int c = w[best] <= 0 ? fallback : Color.rgb((int) (r[best] / w[best]), (int) (g[best] / w[best]), (int) (bl[best] / w[best]));
            if (domCache.size() > 64) domCache.clear();
            domCache.put(b, c);
            return c;
        } catch (Exception e) { return fallback; }
    }
}
