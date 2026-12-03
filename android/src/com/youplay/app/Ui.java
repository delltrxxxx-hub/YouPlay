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

    /** id, name, description, preview background, preview accent */
    static final String[][] THEMES = {
        {"spotify", "Spotify-стиль", "Чёрный, зелёный акцент, плеер в цвет обложки"},
        {"classic", "YouPlay", "Тёплый, мягкие формы, размытая обложка"},
        {"midnight", "Полночь", "Глубокий синий, плеер в цвет обложки"},
        {"amoled", "AMOLED", "Чистый чёрный — бережёт батарею"},
    };
    static int defaultAccent(String id) {
        switch (id) { case "classic": return 0xFFFF5A36; case "midnight": return 0xFF4A7DFF; case "amoled": return 0xFFFF3D6E; default: return 0xFF1ED760; }
    }
    static int previewBg(String id) { switch (id) { case "classic": return 0xFF1C1512; case "midnight": return 0xFF141925; case "amoled": return 0xFF000000; default: return 0xFF121212; } }
    static void theme(String id, int accent) {
        THEME = id;
        switch (id) {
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

    static TextView pill(String label, boolean filled, Runnable onClick) {
        TextView t = text(label, 14, filled ? onAccent() : TEXT, true);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(18), 0, dp(18), 0);
        GradientDrawable g = round(filled ? ACCENT : Color.TRANSPARENT, 22);
        if (!filled) g.setStroke(dp(1), alpha(TEXT, 0x70));
        t.setBackground(ripple(g, true));
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        if (onClick != null) clickable(t, onClick);
        return t;
    }
    static TextView chip(String label, boolean on) {
        TextView t = text(label, 13.5f, on ? onAccent() : TEXT, false);
        t.setGravity(Gravity.CENTER); t.setPadding(dp(14), 0, dp(14), 0);
        t.setBackground(ripple(round(on ? ACCENT : S2, 16), true));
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
