package com.onknight.mercury;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

/** Small helpers for phone numbers and contact-name lookups. */
public final class ContactUtils {

    private ContactUtils() { }

    /** Returns the contact's display name, or the number itself if unknown / no permission. */
    public static String lookupName(Context ctx, String number) {
        if (number == null || number.isEmpty()) return "Unknown";
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number));
            try (Cursor c = ctx.getContentResolver().query(uri,
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String n = c.getString(0);
                    if (n != null && !n.isEmpty()) return n;
                }
            }
        } catch (Exception ignored) {
            // no READ_CONTACTS permission or malformed number
        }
        return number;
    }

    /** Digits only, e.g. "+1 (555) 123-4567" -> "15551234567". */
    public static String digitsOnly(String number) {
        return number == null ? "" : number.replaceAll("[^0-9]", "");
    }

    /** Keeps a leading '+' and digits, e.g. "+15551234567". */
    public static String plusDigits(String number) {
        if (number == null) return "";
        String t = number.trim();
        String d = digitsOnly(t);
        return t.startsWith("+") ? "+" + d : d;
    }

    /** Last 10 digits, used to match the same person across number formats. */
    public static String last10(String number) {
        String d = digitsOnly(number);
        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }
}
