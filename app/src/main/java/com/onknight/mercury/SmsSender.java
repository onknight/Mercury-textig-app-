package com.onknight.mercury;

import android.app.role.RoleManager;
import android.content.ContentValues;
import android.content.Context;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsManager;

import java.util.ArrayList;

/** Sends a text via SmsManager and, when Mercury is the default SMS app, records it in the Sent box. */
public final class SmsSender {

    private SmsSender() { }

    /**
     * True when Mercury is the phone's default texting app.
     * Android 10+ tracks this as the SMS "role"; some phones (OnePlus/ColorOS included) don't
     * report it through the older getDefaultSmsPackage() call, so the role is checked first.
     */
    public static boolean isDefaultSmsApp(Context ctx) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                RoleManager rm = ctx.getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)
                        && rm.isRoleHeld(RoleManager.ROLE_SMS)) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            return ctx.getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(ctx));
        } catch (Exception e) {
            return false;
        }
    }

    /** Shown only when Android actually refused a delete. */
    public static final String DELETE_REFUSED =
            "Android didn't allow the delete. Check Settings > Apps > Default apps > SMS app is set to Mercury.";

    public static void send(Context ctx, String address, String body) {
        SmsManager sm = Build.VERSION.SDK_INT >= 31
                ? ctx.getSystemService(SmsManager.class)
                : SmsManager.getDefault();
        ArrayList<String> parts = sm.divideMessage(body);
        if (parts.size() > 1) {
            sm.sendMultipartTextMessage(address, null, parts, null, null);
        } else {
            sm.sendTextMessage(address, null, body, null, null);
        }

        // The system only writes sent messages for us when we are NOT the default app.
        if (isDefaultSmsApp(ctx)) {
            ContentValues v = new ContentValues();
            v.put(Telephony.Sms.ADDRESS, address);
            v.put(Telephony.Sms.BODY, body);
            v.put(Telephony.Sms.DATE, System.currentTimeMillis());
            v.put(Telephony.Sms.READ, 1);
            v.put(Telephony.Sms.SEEN, 1);
            v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT);
            try {
                ctx.getContentResolver().insert(Telephony.Sms.Sent.CONTENT_URI, v);
            } catch (Exception ignored) {
                // best effort
            }
        }
    }
}
