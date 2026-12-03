package com.youplay.app;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

/** Holds one square child (the cover) as large as fits, centred. */
final class Fit extends FrameLayout {
    Fit(Context c) { super(c); setClipChildren(false); setClipToPadding(false); }
    @Override protected void onMeasure(int w, int h) {
        int W = MeasureSpec.getSize(w), H = MeasureSpec.getSize(h);
        int s = Math.max(0, Math.min(W - getPaddingLeft() - getPaddingRight(), H - getPaddingTop() - getPaddingBottom()));
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY));
        setMeasuredDimension(W, H);
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i); int s = c.getMeasuredWidth();
            int x = (r - l - s) / 2, y = (b - t - s) / 2;
            c.layout(x, y, x + s, y + s);
        }
    }
}
