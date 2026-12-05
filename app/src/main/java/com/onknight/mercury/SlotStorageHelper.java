package com.onknight.mercury;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Persists the 12 speed-dial slots, wallpaper URI, accent colour and settings in SharedPreferences. */
public class SlotStorageHelper {

    public static final int SLOT_COUNT = 12;

    private static final String PREFS = "mercury_prefs";
    private static final String KEY_SLOTS = "slots";
    private static final String KEY_WALLPAPER = "wallpaper_uri";
    private static final String KEY_AUTO_READ = "auto_read";
    private static final String KEY_ACCENT = "accent_color";

    private final SharedPreferences prefs;

    public SlotStorageHelper(Context ctx) {
        prefs = ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public List<ContactSlot> loadSlots() {
        List<ContactSlot> list = new ArrayList<>();
        String raw = prefs.getString(KEY_SLOTS, null);
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length() && i < SLOT_COUNT; i++) {
                    list.add(ContactSlot.fromJson(arr.optJSONObject(i)));
                }
            } catch (JSONException ignored) {
                list.clear();
            }
        }
        while (list.size() < SLOT_COUNT) list.add(new ContactSlot());
        return list;
    }

    public void saveSlots(List<ContactSlot> slots) {
        JSONArray arr = new JSONArray();
        for (ContactSlot s : slots) arr.put(s.toJson());
        prefs.edit().putString(KEY_SLOTS, arr.toString()).apply();
    }

    public String getWallpaperUri() {
        return prefs.getString(KEY_WALLPAPER, null);
    }

    public void setWallpaperUri(String uri) {
        SharedPreferences.Editor e = prefs.edit();
        if (uri == null) e.remove(KEY_WALLPAPER);
        else e.putString(KEY_WALLPAPER, uri);
        e.apply();
    }

    public boolean isAutoRead() {
        return prefs.getBoolean(KEY_AUTO_READ, false);
    }

    public void setAutoRead(boolean on) {
        prefs.edit().putBoolean(KEY_AUTO_READ, on).apply();
    }

    /** The user's chosen accent colour (ARGB). Defaults to Mercury cyan. */
    public int getAccentColor() {
        return prefs.getInt(KEY_ACCENT, MercuryTheme.DEFAULT_ACCENT);
    }

    public void setAccentColor(int color) {
        prefs.edit().putInt(KEY_ACCENT, color | 0xFF000000).apply();
    }
}
