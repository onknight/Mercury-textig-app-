package com.onknight.mercury;

import org.json.JSONException;
import org.json.JSONObject;

/** One speed-dial tile. An empty slot has a null/empty number. */
public class ContactSlot {

    public static final String CH_SMS = "SMS";
    public static final String CH_WHATSAPP = "WHATSAPP";
    public static final String CH_MESSENGER = "MESSENGER";
    public static final String CH_SIGNAL = "SIGNAL";
    public static final String CH_TELEGRAM = "TELEGRAM";

    public String name = "";
    public String number = "";
    public String photoUri = null;
    public boolean customPhoto = false;
    public String channel = CH_SMS;

    public boolean isEmpty() {
        return number == null || number.trim().isEmpty();
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("name", name);
            o.put("number", number);
            o.put("photoUri", photoUri == null ? JSONObject.NULL : photoUri);
            o.put("customPhoto", customPhoto);
            o.put("channel", channel);
        } catch (JSONException ignored) {
        }
        return o;
    }

    public static ContactSlot fromJson(JSONObject o) {
        ContactSlot s = new ContactSlot();
        if (o == null) return s;
        s.name = o.optString("name", "");
        s.number = o.optString("number", "");
        s.photoUri = o.isNull("photoUri") ? null : o.optString("photoUri", null);
        s.customPhoto = o.optBoolean("customPhoto", false);
        s.channel = o.optString("channel", CH_SMS);
        return s;
    }
}
