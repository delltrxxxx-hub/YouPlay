package com.youplay.app;

import android.content.Context;
import android.content.Intent;
import android.view.ViewGroup;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** A WebView whose renderer crashed must not take the whole app down with it. */
class SafeClient extends WebViewClient {
    final boolean critical;
    SafeClient() { this(false); }
    SafeClient(boolean critical) { this.critical = critical; }
    @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { gone(v, critical); return true; }

    static void gone(WebView v, boolean critical) {
        Context c = v.getContext().getApplicationContext();
        try { if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v); v.destroy(); } catch (Throwable ignored) {}
        if (!critical) return;
        // the hidden player page is gone: start YouPlay again cleanly instead of showing a crash dialog
        Intent i = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK); c.startActivity(i); }
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
