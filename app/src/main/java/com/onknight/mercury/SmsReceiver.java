package com.onknight.mercury;

import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** Receives SMS_DELIVER (only delivered to the default SMS app), stores it, notifies, optionally speaks it. */
public class SmsReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(intent.getAction())) return;

        SmsMessage[] msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (msgs == null || msgs.length == 0) return;

        String address = msgs[0].getOriginatingAddress();
        long sent = msgs[0].getTimestampMillis();
        StringBuilder sb = new StringBuilder();
        for (SmsMessage m : msgs) {
            if (m != null && m.getMessageBody() != null) sb.append(m.getMessageBody());
        }
        final String body = sb.toString();

        // As the default SMS app, we are responsible for writing the message to the inbox.
        ContentValues v = new ContentValues();
        v.put(Telephony.Sms.ADDRESS, address);
        v.put(Telephony.Sms.BODY, body);
        v.put(Telephony.Sms.DATE, System.currentTimeMillis());
        v.put(Telephony.Sms.DATE_SENT, sent);
        v.put(Telephony.Sms.READ, 0);
        v.put(Telephony.Sms.SEEN, 0);
        v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX);
        try {
            context.getContentResolver().insert(Telephony.Sms.Inbox.CONTENT_URI, v);
        } catch (Exception ignored) {
            // still notify the user
        }

        final String name = ContactUtils.lookupName(context, address);
        NotificationHelper.showMessage(context, address, name, body);

        if (new SlotStorageHelper(context).isAutoRead()) {
            final PendingResult pending = goAsync();
            String spoken = body.length() > 300 ? body.substring(0, 300) : body;
            TtsHelper.speakOnce(context, "New message from " + name + ": " + spoken, pending::finish);
        }
    }
}
