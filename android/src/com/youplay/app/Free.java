package com.youplay.app;

import android.content.Context;
import android.widget.FrameLayout;

/** A window onto a child that may be taller than it (the lyrics slide inside it). */
final class Free extends FrameLayout {
    Free(Context c) { super(c); }
    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        int cw = getMeasuredWidth() - getPaddingLeft() - getPaddingRight();
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.max(0, cw), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }
}
