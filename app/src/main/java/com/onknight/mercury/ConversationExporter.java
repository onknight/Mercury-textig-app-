package com.onknight.mercury;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Telephony;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Saves a whole conversation as a plain .txt file, for example:
 *
 *   Conversation with Sarah K. (+1 905-555-1234)
 *   Saved from Mercury on 12/05/26 11:20 AM
 *
 *   12/04/26 3:04 PM  Sarah K.: Are we still on for Saturday?
 *   12/04/26 3:06 PM  Me: Yes! [Picture]
 *
 * Usage: call {@link #start} to show Android's "Save as" screen, then pass the result
 * from onActivityResult to {@link #onSaveLocationChosen}.
 */
public final class ConversationExporter {

    public static final int REQ_SAVE_TEXT = 40;

    private static final SimpleDateFormat STAMP = new SimpleDateFormat("MM/dd/yy h:mm a", Locale.US);

    // The conversation waiting for the user to pick a save location.
    private static String pendingAddress;
    private static String pendingName;

    private ConversationExporter() { }

    /** Opens the system "Save as" screen with a suggested file name. */
    public static void start(Activity act, String address, String name) {
        pendingAddress = address;
        pendingName = name == null ? address : name;
        String day = new SimpleDateFormat("MM-dd-yy", Locale.US).format(new Date());
        String file = ("Mercury - " + safe(pendingName) + " - " + day + ".txt").replaceAll(" +", " ");
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TITLE, file);
        try {
            act.startActivityForResult(i, REQ_SAVE_TEXT);
        } catch (Exception e) {
            Toast.makeText(act, "No file saver found on this phone", Toast.LENGTH_LONG).show();
        }
    }

    /** Call from onActivityResult when requestCode == REQ_SAVE_TEXT. */
    public static void onSaveLocationChosen(Activity act, int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null
                || pendingAddress == null) return;
        final Uri target = data.getData();
        final String address = pendingAddress;
        final String name = pendingName;
        final Context app = act.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String msg;
            try {
                String text = build(app, address, name);
                try (OutputStream os = app.getContentResolver().openOutputStream(target, "wt")) {
                    if (os == null) throw new Exception("couldn't open the file");
                    os.write(text.getBytes(StandardCharsets.UTF_8));
                }
                msg = "Conversation saved";
            } catch (Exception e) {
                msg = "Couldn't save: " + e.getMessage();
            }
            final String m = msg;
            main.post(() -> Toast.makeText(app, m, Toast.LENGTH_LONG).show());
        }).start();
    }

    private static class Line {
        long date;
        boolean outgoing;
        String text;
    }

    /** Builds the text of the whole conversation, oldest message first. */
    static String build(Context ctx, String address, String name) {
        long threadId = Telephony.Threads.getOrCreateThreadId(ctx, address);
        List<Line> lines = new ArrayList<>();

        try (Cursor c = ctx.getContentResolver().query(Telephony.Sms.CONTENT_URI,
                new String[]{Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE},
                Telephony.Sms.THREAD_ID + "=?", new String[]{String.valueOf(threadId)},
                Telephony.Sms.DATE + " ASC")) {
            while (c != null && c.moveToNext()) {
                Line l = new Line();
                l.text = c.getString(0) == null ? "" : c.getString(0);
                l.date = c.getLong(1);
                l.outgoing = c.getInt(2) != Telephony.Sms.MESSAGE_TYPE_INBOX;
                lines.add(l);
            }
        }
        try {
            for (MmsStore.Item it : MmsStore.loadThread(ctx, threadId)) {
                Line l = new Line();
                l.date = it.dateMs;
                l.outgoing = it.outgoing;
                String pics = it.images.isEmpty() ? ""
                        : (it.images.size() == 1 ? "[Picture]" : "[" + it.images.size() + " pictures]");
                l.text = (it.text + " " + pics).trim();
                if (l.text.isEmpty()) l.text = "[Picture message]";
                lines.add(l);
            }
        } catch (Exception ignored) {
        }
        lines.sort((a, b) -> Long.compare(a.date, b.date));

        StringBuilder sb = new StringBuilder();
        sb.append("Conversation with ").append(name);
        if (!name.equals(address)) sb.append(" (").append(address).append(")");
        sb.append("\nSaved from Mercury on ").append(STAMP.format(new Date()));
        sb.append("\n").append(lines.size()).append(lines.size() == 1 ? " message" : " messages");
        sb.append("\n\n");
        for (Line l : lines) {
            sb.append(STAMP.format(new Date(l.date))).append("  ")
              .append(l.outgoing ? "Me" : name).append(": ")
              .append(l.text.replace("\n", "\n    ")) // indent extra lines of long messages
              .append("\n");
        }
        return sb.toString();
    }

    /** Keeps file names to letters, digits, spaces, dots, dashes and underscores. */
    private static String safe(String s) {
        String t = s.replaceAll("[^\\p{L}\\p{N} ._-]", "").trim();
        return t.isEmpty() ? "conversation" : t;
    }
}
