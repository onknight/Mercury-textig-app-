package com.onknight.mercury;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.Switch;
import android.widget.TextView;

/**
 * The user's accent colour (default Mercury cyan) and the shapes drawn in it.
 *
 * Android colour resources can't change at run time, so every accent-coloured
 * border, pill, bubble and icon is built here in code from the saved colour.
 */
public final class MercuryTheme {

    public static final int DEFAULT_ACCENT = 0xFF64E9EE;   // Mercury cyan
    private static final int OBSIDIAN = 0xFF0A0A0F;
    private static final int CARD = 0xFF14141E;

    /** Ready-made swatches shown in the colour picker (first = default). */
    public static final int[] PRESETS = {
            0xFF64E9EE, // Mercury cyan
            0xFF4FA8FF, // sky blue
            0xFF3D5AFE, // electric blue
            0xFFA66BFF, // violet
            0xFFE056FD, // magenta
            0xFFFF5C93, // pink
            0xFFFF4D4D, // red
            0xFFFF9F43, // orange
            0xFFFFD43B, // gold
            0xFFB8F23D, // lime
            0xFF3DDC84, // green
            0xFFE8E8F0  // silver
    };

    private MercuryTheme() { }

    public static int accent(Context ctx) {
        return new SlotStorageHelper(ctx).getAccentColor();
    }

    /** Dark text on light accents, white text on dark ones, so pill and button labels stay readable. */
    public static int onAccent(int accent) {
        double r = Color.red(accent) / 255.0, g = Color.green(accent) / 255.0, b = Color.blue(accent) / 255.0;
        double lum = 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b);
        return lum > 0.30 ? OBSIDIAN : Color.WHITE;
    }

    private static double lin(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** The accent at 40% opacity, used for empty tiles and the input box outline. */
    public static int dim(int accent) {
        return (accent & 0x00FFFFFF) | 0x66000000;
    }

    public static String hex(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }

    // ---------- Shapes (replacing the old bg_*.xml drawables) ----------

    private static float px(Context ctx, float dp) {
        return dp * ctx.getResources().getDisplayMetrics().density;
    }

    private static GradientDrawable rect(Context ctx, int fill, float strokeDp, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        if (strokeDp > 0) d.setStroke(Math.round(px(ctx, strokeDp)), stroke);
        d.setCornerRadius(px(ctx, radiusDp));
        return d;
    }

    private static GradientDrawable oval(Context ctx, int fill, float strokeDp, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        d.setStroke(Math.round(px(ctx, strokeDp)), stroke);
        return d;
    }

    /** "TAP A CONTACT TO TEXT" pill and the buttons in the edit dialog. */
    public static Drawable pill(Context ctx, int a)       { return rect(ctx, a, 0, 0, 40); }
    /** Round bottom-nav buttons and the mic button. */
    public static Drawable navCircle(Context ctx, int a)  { return oval(ctx, 0xE614141E, 3, a); }
    /** Glowing border around a contact photo. */
    public static Drawable tileBorder(Context ctx, int a) { return rect(ctx, 0x00000000, 3, a, 22); }
    /** Empty "+" tile. */
    public static Drawable tileEmpty(Context ctx, int a)  { return rect(ctx, 0x3314141E, 2, dim(a), 22); }
    /** W / M / S channel badge. */
    public static Drawable badge(Context ctx, int a)      { return oval(ctx, OBSIDIAN, 2, a); }
    /** Background of every pop-up dialog. */
    public static Drawable dialog(Context ctx, int a)     { return rect(ctx, CARD, 2, a, 20); }
    /** Chat text box. */
    public static Drawable input(Context ctx, int a)      { return rect(ctx, 0xFF1E1E2A, 2, dim(a), 26); }
    /** SEND button. */
    public static Drawable send(Context ctx, int a)       { return rect(ctx, a, 0, 0, 26); }
    /** Your own message bubbles. */
    public static Drawable bubbleOut(Context ctx, int a)  { return rect(ctx, a, 0, 0, 20); }

    // ---------- Applying the colour to widgets ----------

    public static void tint(ImageView v, int color) {
        v.setImageTintList(ColorStateList.valueOf(color));
    }

    public static void tintSwitch(Switch s, int a) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{a, 0xFFBBBBC4}));
        s.setTrackTintList(new ColorStateList(states, new int[]{dim(a), 0x55FFFFFF}));
    }

    public static void tintCheck(CompoundButton b, int a) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        b.setButtonTintList(new ColorStateList(states, new int[]{a, 0xFF8A8A96}));
    }

    /** Call right after dialog.show(): recolours its border and its buttons. */
    public static void style(AlertDialog d) {
        Context ctx = d.getContext();
        int a = accent(ctx);
        if (d.getWindow() != null) d.getWindow().setBackgroundDrawable(dialog(ctx, a));
        int[] which = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL};
        for (int w : which) {
            Button b = d.getButton(w);
            if (b != null) b.setTextColor(a);
        }
    }

    /** Text drawn in the accent, with the matching glow when it has one. */
    public static void accentText(TextView t, int a, boolean glow) {
        t.setTextColor(a);
        if (glow) t.setShadowLayer(14f, 0f, 0f, a);
    }
}
