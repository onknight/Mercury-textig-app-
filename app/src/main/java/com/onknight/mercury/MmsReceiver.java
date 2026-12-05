package com.onknight.mercury;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsManager;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

/**
 * Incoming picture messages.
 *
 * 1. The carrier sends a small WAP push (WAP_PUSH_DELIVER) saying a message is waiting.
 * 2. We ask Android to download it ({@link #onReceive}).
 * 3. {@link Downloaded} reads the downloaded PDU, stores it in the inbox, acknowledges it,
 *    notifies, and reads it aloud if Auto-Read is on.
 */
public class MmsReceiver extends BroadcastReceiver {

    private static final String ACTION_DOWNLOADED = "com.onknight.mercury.MMS_DOWNLOADED";
    private static final String EXTRA_FILE = "file";
    private static final String EXTRA_FROM = "from";
    private static final String EXTRA_TR_ID = "tr_id";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION.equals(intent.getAction())) return;
        byte[] data = intent.getByteArrayExtra("data");
        if (data == null) return;

        MmsPdu.Parsed n;
        try {
            n = MmsPdu.parse(data);
        } catch (Exception e) {
            return;
        }
        if (n.messageType != MmsPdu.TYPE_NOTIFICATION_IND || n.contentLocation == null) return;

        String name = "recv_" + System.currentTimeMillis() + ".pdu";
        Intent done = new Intent(ACTION_DOWNLOADED).setClass(context, Downloaded.class);
        done.putExtra(EXTRA_FILE, name);
        done.putExtra(EXTRA_FROM, n.from);
        done.putExtra(EXTRA_TR_ID, n.transactionId);
        PendingIntent pi = PendingIntent.getBroadcast(context, name.hashCode(), done,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        try {
            SmsManager sm = Build.VERSION.SDK_INT >= 31
                    ? context.getSystemService(SmsManager.class) : SmsManager.getDefault();
            sm.downloadMultimediaMessage(context, n.contentLocation,
                    MmsFileProvider.uriFor(context, name), null, pi);
        } catch (Exception e) {
            String who = n.from == null ? "someone" : ContactUtils.lookupName(context, n.from);
            NotificationHelper.showMessage(context, n.from, who,
                    "Sent you a picture message, but it couldn't be downloaded. Check mobile data is on.");
        }
    }

    /** Called by Android when the download finishes. */
    public static class Downloaded extends BroadcastReceiver {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            final boolean ok = getResultCode() == android.app.Activity.RESULT_OK;
            final PendingResult pending = goAsync();
            new Thread(() -> {
                boolean speaking = false;
                try {
                    speaking = handle(context, intent, ok, pending);
                } catch (Exception ignored) {
                } finally {
                    if (!speaking) pending.finish();
                }
            }).start();
        }

        /** @return true if Auto-Read took over finishing the receiver. */
        private boolean handle(Context context, Intent intent, boolean ok, PendingResult pending)
                throws Exception {
            String fromHint = intent.getStringExtra(EXTRA_FROM);
            File f = MmsFileProvider.file(context, intent.getStringExtra(EXTRA_FILE));
            if (!ok || !f.exists() || f.length() == 0) {
                String who = fromHint == null ? "Someone" : ContactUtils.lookupName(context, fromHint);
                NotificationHelper.showMessage(context, fromHint, who,
                        "Picture message couldn't be downloaded. Check mobile data is on.");
                f.delete();
                return false;
            }

            MmsPdu.Parsed m = MmsPdu.parse(Files.readAllBytes(f.toPath()));
            f.delete();
            String from = m.from != null ? m.from : fromHint;
            if (from == null) from = "Unknown";

            List<MmsPdu.Part> parts = m.parts;
            if (m.subject != null && !m.subject.trim().isEmpty()) {
                // Keep the subject visible by storing it as a text part.
                parts.add(0, new MmsPdu.Part("text/plain", "subject.txt",
                        m.subject.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            }
            if (SmsSender.isDefaultSmsApp(context)) {
                MmsStore.save(context, MmsStore.BOX_INBOX, from, parts,
                        intent.getStringExtra(EXTRA_TR_ID), m.messageId);
            }
            MmsSender.sendNotifyResp(context, intent.getStringExtra(EXTRA_TR_ID));

            StringBuilder text = new StringBuilder();
            int pictures = 0;
            for (MmsPdu.Part p : parts) {
                if (p.isImage()) pictures++;
                else if (p.isText()) {
                    if (text.length() > 0) text.append(" ");
                    text.append(p.text().trim());
                }
            }
            String name = ContactUtils.lookupName(context, from);
            String summary = (pictures > 0 ? (pictures == 1 ? "📷 Picture" : "📷 " + pictures + " pictures") : "")
                    + (pictures > 0 && text.length() > 0 ? ": " : "") + text;
            if (summary.isEmpty()) summary = "Picture message";
            NotificationHelper.showMessage(context, from, name, summary);

            if (new SlotStorageHelper(context).isAutoRead()) {
                String spoken = "New picture message from " + name
                        + (text.length() > 0 ? ": " + (text.length() > 300 ? text.substring(0, 300) : text) : "");
                // The speech engine is started from the main thread.
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                        TtsHelper.speakOnce(context, spoken, pending::finish));
                return true;
            }
            return false;
        }
    }
}
