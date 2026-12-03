package com.nikhil.forge;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small helper toolkit for building the dark FORGE UI in code (no XML, no libraries). */
final class UI {
    static final int BG = 0xFF0A0A0B, CARD = 0xFF141416, CARD2 = 0xFF1B1B1E, CARD3 = 0xFF232327, LINE = 0x14FFFFFF;
    static final int TEXT = 0xFFF4F4F5, TEXT2 = 0xFFA1A1AA, TEXT3 = 0xFF71717A;
    static final int ACCENT = 0xFFFF6A1F, ACCENT_SOFT = 0x26FF6A1F, INK = 0xFF140A04;
    static final int GOOD = 0xFF53C556, GOOD_SOFT = 0x2653C556, BLUE = 0xFF338CED, BLUE_SOFT = 0x26338CED, ROSE = 0xFFE8456A, VIOLET = 0xFF9887EF;

    static float density = 3f;
    static Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static Typeface BLACK = Typeface.create("sans-serif-black", Typeface.NORMAL);
    static Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static Typeface REG = Typeface.create("sans-serif", Typeface.NORMAL);

    static void init(Context c) { density = c.getResources().getDisplayMetrics().density; }
    static int dp(float v) { return Math.round(v * density); }

    static GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }
    static GradientDrawable round(int color, float radiusDp, int stroke) {
        GradientDrawable g = round(color, radiusDp);
        g.setStroke(dp(1), stroke);
        return g;
    }
    static Drawable pressable(Drawable content, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, round(0xFFFFFFFF, radiusDp));
    }

    static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(true);
        t.setLineSpacing(0, 1.12f);
        return t;
    }
    static TextView h1(Context c, CharSequence s) { TextView t = text(c, s, 30, TEXT, BLACK); t.setLetterSpacing(-0.02f); return t; }
    static TextView h2(Context c, CharSequence s) { TextView t = text(c, s, 21, TEXT, BOLD); t.setLetterSpacing(-0.01f); return t; }
    static TextView h3(Context c, CharSequence s) { return text(c, s, 16.5f, TEXT, BOLD); }
    static TextView body(Context c, CharSequence s) { return text(c, s, 14.5f, TEXT2, REG); }
    static TextView small(Context c, CharSequence s) { return text(c, s, 12.5f, TEXT3, MED); }
    static TextView eyebrow(Context c, CharSequence s) {
        TextView t = text(c, s.toString().toUpperCase(), 11.5f, TEXT3, BOLD);
        t.setLetterSpacing(0.09f);
        return t;
    }

    static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(round(CARD, 22, LINE));
        l.setPadding(dp(18), dp(16), dp(18), dp(16));
        return l;
    }
    static LinearLayout cardTint(Context c, int tint) {
        LinearLayout l = col(c);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{tint, CARD, CARD});
        g.setCornerRadius(dp(22));
        g.setStroke(dp(1), LINE);
        l.setBackground(g);
        l.setPadding(dp(18), dp(16), dp(18), dp(16));
        return l;
    }

    /** Big rounded button. style: 0 = accent, 1 = ghost, 2 = soft accent, 3 = danger, 4 = good */
    static TextView button(Context c, String label, int style) {
        TextView b = text(c, label, 16, TEXT, BOLD);
        int bg, fg;
        switch (style) {
            case 1: bg = CARD3; fg = TEXT; break;
            case 2: bg = ACCENT_SOFT; fg = 0xFFFF8B4D; break;
            case 3: bg = 0x26EB6263; fg = 0xFFFF8A8B; break;
            case 4: bg = GOOD; fg = INK; break;
            default: bg = ACCENT; fg = INK;
        }
        b.setTextColor(fg);
        b.setGravity(Gravity.CENTER);
        b.setBackground(pressable(round(bg, 16), 16));
        b.setMinHeight(dp(54));
        b.setPadding(dp(18), dp(12), dp(18), dp(12));
        b.setClickable(true);
        return b;
    }
    static TextView smallButton(Context c, String label, int style) {
        TextView b = button(c, label, style);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        b.setMinHeight(dp(40));
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        b.setBackground(pressable(round(style == 1 ? CARD3 : style == 2 ? ACCENT_SOFT : style == 3 ? 0x26EB6263 : style == 4 ? GOOD : ACCENT, 12), 12));
        return b;
    }
    static TextView chip(Context c, String label, int bg, int fg) {
        TextView t = text(c, label, 12, fg, BOLD);
        t.setBackground(round(bg, 99));
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static View space(Context c, float h) { View v = new View(c); v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h))); return v; }
    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.topMargin = dp(12); lp.bottomMargin = dp(12);
        v.setLayoutParams(lp);
        return v;
    }
    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams match() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    static LinearLayout.LayoutParams weight(float w) { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w); }
    static LinearLayout.LayoutParams wrap() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    static LinearLayout.LayoutParams withTop(LinearLayout.LayoutParams p, float top) { p.topMargin = dp(top); return p; }
    static LinearLayout.LayoutParams withLeft(LinearLayout.LayoutParams p, float left) { p.leftMargin = dp(left); return p; }
    static FrameLayout.LayoutParams frameMatch() { return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); }

    /** Numbered badge (1, 2, 3…) */
    static TextView badge(Context c, String s, int bg, int fg, float size) {
        TextView t = text(c, s, 13, fg, BLACK);
        t.setGravity(Gravity.CENTER);
        t.setBackground(round(bg, size * 0.32f));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return t;
    }
}
