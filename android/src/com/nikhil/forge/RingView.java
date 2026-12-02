package com.nikhil.forge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Circular countdown ring with a big number and a label in the middle. */
final class RingView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), prog = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG), sub = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float value = 1f;
    private String center = "", top = "", bottom = "";

    RingView(Context c) {
        super(c);
        track.setStyle(Paint.Style.STROKE); track.setColor(0x14FFFFFF); track.setStrokeWidth(UI.dp(14));
        prog.setStyle(Paint.Style.STROKE); prog.setStrokeCap(Paint.Cap.ROUND); prog.setStrokeWidth(UI.dp(14)); prog.setColor(UI.ACCENT);
        big.setColor(UI.TEXT); big.setTypeface(UI.BLACK); big.setTextAlign(Paint.Align.CENTER);
        label.setColor(UI.TEXT2); label.setTypeface(UI.BOLD); label.setTextAlign(Paint.Align.CENTER); label.setLetterSpacing(0.1f);
        sub.setColor(UI.TEXT3); sub.setTypeface(UI.MED); sub.setTextAlign(Paint.Align.CENTER);
    }
    void set(float v, String centerText, String topLabel, String bottomText, int color) {
        value = Math.max(0f, Math.min(1f, v)); center = centerText; top = topLabel; bottom = bottomText; prog.setColor(color);
        invalidate();
    }
    @Override protected void onMeasure(int w, int h) {
        int s = Math.min(MeasureSpec.getSize(w), UI.dp(270));
        setMeasuredDimension(s, s);
    }
    @Override protected void onDraw(Canvas c) {
        float s = getWidth(), pad = UI.dp(10);
        box.set(pad, pad, s - pad, s - pad);
        c.drawArc(box, 0, 360, false, track);
        if (value > 0.001f) c.drawArc(box, -90, 360 * value, false, prog);
        big.setTextSize(s * 0.25f);
        label.setTextSize(UI.dp(12.5f));
        sub.setTextSize(UI.dp(13));
        float cy = s / 2f;
        c.drawText(top, s / 2f, cy - s * 0.17f, label);
        c.drawText(center, s / 2f, cy + s * 0.09f, big);
        c.drawText(bottom, s / 2f, cy + s * 0.22f, sub);
    }
}
