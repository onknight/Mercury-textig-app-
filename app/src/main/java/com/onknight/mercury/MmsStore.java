package com.onknight.mercury;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes picture messages in Android's shared MMS database.
 * As the default SMS app, Mercury must store every MMS it sends or receives itself.
 */
public final class MmsStore {

    public static final int BOX_INBOX = 1;
    public static final int BOX_SENT = 2;
    public static final int BOX_OUTBOX = 4;
    public static final int BOX_FAILED = 5;

    private static final int ADDR_FROM = 137;
    private static final int ADDR_TO = 151;
    private static final int UTF8 = 106;

    private static final Uri MMS = Uri.parse("content://mms");
    private static final Uri PARTS = Uri.parse("content://mms/part");

    private MmsStore() { }

    /** One picture message as the chat screen shows it. */
    public static class Item {
        public long id;
        public long dateMs;
        public boolean outgoing;
        public int box;
        public String text = "";
        public final List<Uri> images = new ArrayList<>();
    }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    /**
     * Stores a message and its parts.
     * @param box BOX_INBOX for received, BOX_OUTBOX while sending
     * @return the message's URI (content://mms/ID) or null
     */
    public static Uri save(Context ctx, int box, String address, List<MmsPdu.Part> parts,
                           String transactionId, String messageId) {
        ContentResolver cr = ctx.getContentResolver();
        long threadId = android.provider.Telephony.Threads.getOrCreateThreadId(ctx, address);
        long nowSec = System.currentTimeMillis() / 1000;
        boolean incoming = box == BOX_INBOX;

        int size = 0;
        for (MmsPdu.Part p : parts) size += p.data == null ? 0 : p.data.length;

        ContentValues v = new ContentValues();
        v.put("thread_id", threadId);
        v.put("date", nowSec);
        v.put("date_sent", nowSec);
        v.put("msg_box", box);
        v.put("read", incoming ? 0 : 1);
        v.put("seen", incoming ? 0 : 1);
        v.put("m_type", incoming ? MmsPdu.TYPE_RETRIEVE_CONF : MmsPdu.TYPE_SEND_REQ);
        v.put("v", 18); // MMS 1.2
        v.put("ct_t", "application/vnd.wap.multipart.related");
        v.put("m_cls", "personal");
        v.put("m_size", size);
        if (transactionId != null) v.put("tr_id", transactionId);
        if (messageId != null) v.put("m_id", messageId);

        Uri boxUri = Uri.parse("content://mms/" + (incoming ? "inbox" : "outbox"));
        Uri msg = cr.insert(boxUri, v);
        if (msg == null) return null;
        String id = msg.getLastPathSegment();

        // Addresses
        Uri addrUri = Uri.parse("content://mms/" + id + "/addr");
        insertAddr(cr, addrUri, id, incoming ? address : "insert-address-token", ADDR_FROM);
        insertAddr(cr, addrUri, id, incoming ? "insert-address-token" : address, ADDR_TO);

        // Parts
        Uri partUri = Uri.parse("content://mms/" + id + "/part");
        int seq = 0;
        for (MmsPdu.Part p : parts) {
            ContentValues pv = new ContentValues();
            pv.put("mid", id);
            pv.put("seq", p.isSmil() ? -1 : seq++);
            pv.put("ct", p.contentType);
            if (p.contentId != null) pv.put("cid", "<" + p.contentId + ">");
            if (p.name != null) {
                pv.put("cl", p.name);
                pv.put("fn", p.name);
            }
            if (p.isText() || p.isSmil()) {
                pv.put("chset", UTF8);
                pv.put("text", p.text());
                cr.insert(partUri, pv);
            } else {
                Uri saved = cr.insert(partUri, pv);
                if (saved != null && p.data != null) {
                    try (OutputStream os = cr.openOutputStream(saved)) {
                        if (os != null) os.write(p.data);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return msg;
    }

    private static void insertAddr(ContentResolver cr, Uri uri, String msgId, String address, int type) {
        ContentValues a = new ContentValues();
        a.put("msg_id", msgId);
        a.put("address", address);
        a.put("type", type);
        a.put("charset", UTF8);
        cr.insert(uri, a);
    }

    /** Moves a message to another box, e.g. outbox → sent or failed. */
    public static void setBox(Context ctx, Uri msg, int box) {
        if (msg == null) return;
        ContentValues v = new ContentValues();
        v.put("msg_box", box);
        try {
            ctx.getContentResolver().update(msg, v, null, null);
        } catch (Exception ignored) {
        }
    }

    // ------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------

    /** All downloaded picture messages in a conversation, oldest first. */
    public static List<Item> loadThread(Context ctx, long threadId) {
        List<Item> out = new ArrayList<>();
        ContentResolver cr = ctx.getContentResolver();
        try (Cursor c = cr.query(MMS, new String[]{"_id", "date", "msg_box", "sub"},
                "thread_id=? AND m_type!=130", // 130 = a not-yet-downloaded notification
                new String[]{String.valueOf(threadId)}, "date ASC")) {
            while (c != null && c.moveToNext()) {
                Item it = new Item();
                it.id = c.getLong(0);
                it.dateMs = c.getLong(1) * 1000L; // MMS dates are in seconds
                it.box = c.getInt(2);
                it.outgoing = it.box != BOX_INBOX;
                String subject = c.getString(3);
                StringBuilder text = new StringBuilder();
                if (subject != null && !subject.trim().isEmpty()) text.append(subject.trim());
                try (Cursor p = cr.query(PARTS, new String[]{"_id", "ct", "text"},
                        "mid=?", new String[]{String.valueOf(it.id)}, "seq ASC")) {
                    while (p != null && p.moveToNext()) {
                        String ct = p.getString(1);
                        if (ct == null) continue;
                        if (ct.startsWith("image/")) {
                            it.images.add(Uri.parse("content://mms/part/" + p.getLong(0)));
                        } else if (ct.startsWith("text/plain")) {
                            String t = p.getString(2);
                            if (t != null && !t.trim().isEmpty()) {
                                if (text.length() > 0) text.append("\n");
                                text.append(t.trim());
                            }
                        }
                    }
                }
                it.text = text.toString();
                out.add(it);
            }
        }
        return out;
    }

    /** Deletes one picture message. */
    public static int delete(Context ctx, long id) {
        return ctx.getContentResolver().delete(Uri.parse("content://mms/" + id), null, null);
    }
}
