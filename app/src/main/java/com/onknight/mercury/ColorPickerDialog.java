package com.onknight.mercury;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Accent-colour picker: 12 ready-made swatches, plus Hue / Saturation / Brightness
 * sliders and a hex box for any colour at all. A live preview shows the pill and a
 * tile border in the colour before it is saved.
 */
public final class ColorPickerDialog {

    public interface Listener {
        void onColorPicked(int color);
    }

    private final Activity act;
    private final Listener listener;
    private int color;

    private View previewPill;
    private TextView previewText;
    private View previewTile;
    private final View[] swatches = new View[MercuryTheme.PRESETS.length];
    private SeekBar hueBar, satBar, valBar;
    private EditText hexBox;
    private boolean updating = false;

    private ColorPickerDialog(Activity act, int current, Listener listener) {
        this.act = act;
        this.color = current | 0xFF000000;
        this.listener = listener;
    }

    public static void show(Activity act, int current, Listener listener) {
        new ColorPickerDialog(act, current, listener).build();
    }

    private int dp(float v) {
        return Math.round(v * act.getResources().getDisplayMetrics().density);
    }

    private void build() {
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(8));

        // --- Preview: the pill + a tile border, exactly as they'll look ---
        LinearLayout preview = new LinearLayout(act);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setGravity(Gravity.CENTER_VERTICAL);

        previewTile = new View(act);
        preview.addView(previewTile, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout pill = new LinearLayout(act);
        pill.setGravity(Gravity.CENTER);
        previewPill = pill;
        previewText = new TextView(act);
        previewText.setText("TAP A CONTACT");
        previewText.setTextSize(16);
        previewText.setTypeface(previewText.getTypeface(), android.graphics.Typeface.BOLD);
        pill.addView(previewText);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        pillLp.setMarginStart(dp(14));
        preview.addView(pill, pillLp);
        root.addView(preview);

        // --- Swatches ---
        root.addView(label("Ready-made colors"));
        GridLayout grid = new GridLayout(act);
        grid.setColumnCount(6);
        for (int i = 0; i < MercuryTheme.PRESETS.length; i++) {
            final int c = MercuryTheme.PRESETS[i];
            View sw = new View(act);
            sw.setContentDescription(i == 0 ? "Mercury cyan" : MercuryTheme.hex(c));
            sw.setOnClickListener(v -> setColor(c, true));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(i / 6), GridLayout.spec(i % 6, 1f));
            lp.width = 0;
            lp.height = dp(42);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            grid.addView(sw, lp);
            swatches[i] = sw;
        }
        root.addView(grid, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // --- Custom sliders ---
        root.addView(label("Custom color"));
        hueBar = slider(root, "Hue", 360);
        satBar = slider(root, "Saturation", 100);
        valBar = slider(root, "Brightness", 100);

        // --- Hex box ---
        LinearLayout hexRow = new LinearLayout(act);
        hexRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView hexLabel = new TextView(act);
        hexLabel.setText("Hex  #");
        hexLabel.setTextColor(Color.WHITE);
        hexLabel.setTextSize(16);
        hexRow.addView(hexLabel);
        hexBox = new EditText(act);
        hexBox.setTextColor(Color.WHITE);
        hexBox.setTextSize(18);
        hexBox.setSingleLine(true);
        hexBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hexBox.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        hexBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (updating || s.length() != 6) return;
                try {
                    setColor(0xFF000000 | Integer.parseInt(s.toString(), 16), true);
                } catch (NumberFormatException ignored) {
                }
            }
        });
        hexRow.addView(hexBox, new LinearLayout.LayoutParams(dp(130), LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(hexRow);

        ScrollView scroll = new ScrollView(act);
        scroll.addView(root);

        setColor(color, true);

        AlertDialog d = new AlertDialog.Builder(act, R.style.Theme_Mercury_Dialog)
                .setTitle("Accent color")
                .setView(scroll)
                .setPositiveButton("Save", (dlg, w) -> listener.onColorPicked(color))
                .setNeutralButton("Reset", (dlg, w) -> listener.onColorPicked(MercuryTheme.DEFAULT_ACCENT))
                .setNegativeButton("Cancel", null)
                .show();
        MercuryTheme.style(d);
    }

    private TextView label(String text) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextColor(0xFFBBBBC4);
        t.setTextSize(15);
        t.setPadding(0, dp(16), 0, dp(4));
        return t;
    }

    private SeekBar slider(LinearLayout parent, String name, int max) {
        TextView t = new TextView(act);
        t.setText(name);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        parent.addView(t);
        SeekBar sb = new SeekBar(act);
        sb.setMax(max);
        sb.setPadding(dp(8), dp(10), dp(8), dp(10));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser || updating) return;
                float[] hsv = {hueBar.getProgress(), satBar.getProgress() / 100f, valBar.getProgress() / 100f};
                setColor(Color.HSVToColor(hsv), false);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        parent.addView(sb);
        return sb;
    }

    /** @param moveSliders false while the user is dragging a slider, so it doesn't jump. */
    private void setColor(int c, boolean moveSliders) {
        color = c | 0xFF000000;
        updating = true;

        previewPill.setBackground(MercuryTheme.pill(act, color));
        previewText.setTextColor(MercuryTheme.onAccent(color));
        previewTile.setBackground(MercuryTheme.tileBorder(act, color));

        for (int i = 0; i < swatches.length; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(MercuryTheme.PRESETS[i]);
            boolean selected = (MercuryTheme.PRESETS[i] | 0xFF000000) == color;
            g.setStroke(dp(selected ? 4 : 1), selected ? Color.WHITE : 0x55FFFFFF);
            swatches[i].setBackground(g);
        }

        if (moveSliders) {
            float[] hsv = new float[3];
            Color.colorToHSV(color, hsv);
            hueBar.setProgress(Math.round(hsv[0]));
            satBar.setProgress(Math.round(hsv[1] * 100));
            valBar.setProgress(Math.round(hsv[2] * 100));
        }
        int tint = color;
        android.content.res.ColorStateList csl = android.content.res.ColorStateList.valueOf(tint);
        for (SeekBar sb : new SeekBar[]{hueBar, satBar, valBar}) {
            sb.setThumbTintList(csl);
            sb.setProgressTintList(csl);
        }

        String hex = MercuryTheme.hex(color).substring(1);
        if (!hex.equalsIgnoreCase(hexBox.getText().toString())) {
            hexBox.setText(hex);
            hexBox.setSelection(hex.length());
        }
        updating = false;
    }
}
