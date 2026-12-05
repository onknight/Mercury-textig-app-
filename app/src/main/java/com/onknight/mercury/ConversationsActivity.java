package com.onknight.mercury;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Telephony;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Unified inbox: one row per conversation (texts and picture messages), newest first.
 * Long-press a row to delete that conversation; "Delete all" wipes every conversation.
 */
public class ConversationsActivity extends Activity {

    private static class ConvThread {
        long threadId;
        String address;
        String name;
        String snippet;
        long date;
        boolean unread;
    }

    private static final Uri CANONICAL = Uri.parse("content://mms-sms/canonical-addresses");

    private final List<ConvThread> threads = new ArrayList<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private ThreadAdapter adapter;
    private TextView empty;
    private int accent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_conversations);
        ListView list = findViewById(R.id.threadList);
        empty = findViewById(R.id.emptyView);

        accent = MercuryTheme.accent(this);
        ((TextView) findViewById(R.id.convTitle)).setTextColor(accent);
        TextView deleteAll = findViewById(R.id.btnDeleteAll);
        deleteAll.setBackground(MercuryTheme.tileBorder(this, accent));
        deleteAll.setTextColor(accent);
        deleteAll.setOnClickListener(v -> confirmDeleteAll());

        adapter = new ThreadAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            ConvThread t = threads.get(pos);
            Intent i = new Intent(this, ChatActivity.class);
            i.putExtra(ChatActivity.EXTRA_ADDRESS, t.address);
            i.putExtra(ChatActivity.EXTRA_NAME, t.name);
            startActivity(i);
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            showRowMenu(threads.get(pos));
            return true;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    private void load() {
        io.execute(() -> {
            List<ConvThread> result;
            boolean denied = false;
            try {
                result = loadFromThreads();
            } catch (SecurityException e) {
                result = new ArrayList<>();
                denied = true;
            } catch (Exception e) {
                // Some phones don't support the threads query: fall back to texts only.
                try {
                    result = loadFromSms();
                } catch (SecurityException se) {
                    result = new ArrayList<>();
                    denied = true;
                }
            }
            final List<ConvThread> r = result;
            final boolean d = denied;
            main.post(() -> {
                if (isDestroyed()) return;
                threads.clear();
                threads.addAll(r);
                adapter.notifyDataSetChanged();
                empty.setVisibility(threads.isEmpty() ? View.VISIBLE : View.GONE);
                if (d) Toast.makeText(this, "Allow SMS permission to see conversations",
                        Toast.LENGTH_LONG).show();
            });
        });
    }

    /** Every thread, texts and picture messages alike, from Android's threads table. */
    private List<ConvThread> loadFromThreads() {
        Map<String, String> addresses = new HashMap<>();
        try (Cursor c = getContentResolver().query(CANONICAL, new String[]{"_id", "address"},
                null, null, null)) {
            while (c != null && c.moveToNext()) addresses.put(c.getString(0), c.getString(1));
        }

        List<ConvThread> out = new ArrayList<>();
        Uri uri = Telephony.Threads.CONTENT_URI.buildUpon()
                .appendQueryParameter("simple", "true").build();
        try (Cursor c = getContentResolver().query(uri, new String[]{
                        Telephony.Threads._ID, Telephony.Threads.DATE, Telephony.Threads.RECIPIENT_IDS,
                        Telephony.Threads.SNIPPET, Telephony.Threads.READ, Telephony.Threads.MESSAGE_COUNT},
                null, null, Telephony.Threads.DATE + " DESC")) {
            if (c == null) throw new IllegalStateException("no threads cursor");
            while (c.moveToNext()) {
                if (c.getInt(5) == 0) continue; // empty thread
                ConvThread t = new ConvThread();
                t.threadId = c.getLong(0);
                t.date = c.getLong(1);
                String ids = c.getString(2);
                List<String> names = new ArrayList<>();
                if (ids != null) {
                    for (String rid : ids.trim().split(" ")) {
                        String a = addresses.get(rid);
                        if (a == null) continue;
                        if (t.address == null) t.address = a;
                        names.add(ContactUtils.lookupName(this, a));
                    }
                }
                if (t.address == null) continue;
                t.name = String.join(", ", names);
                t.snippet = c.getString(3);
                if (t.snippet == null || t.snippet.trim().isEmpty()) {
                    t.snippet = getString(R.string.picture_message);
                }
                t.unread = c.getInt(4) == 0;
                out.add(t);
            }
        }
        return out;
    }

    /** Fallback: newest text per thread, read straight from the SMS table. */
    private List<ConvThread> loadFromSms() {
        List<ConvThread> out = new ArrayList<>();
        try (Cursor c = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                new String[]{Telephony.Sms.THREAD_ID, Telephony.Sms.ADDRESS,
                        Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.READ},
                null, null, Telephony.Sms.DATE + " DESC")) {
            Set<Long> seen = new HashSet<>();
            while (c != null && c.moveToNext() && out.size() < 300) {
                long tid = c.getLong(0);
                if (!seen.add(tid)) continue;
                ConvThread t = new ConvThread();
                t.threadId = tid;
                t.address = c.getString(1);
                t.snippet = c.getString(2);
                t.date = c.getLong(3);
                t.unread = c.getInt(4) == 0;
                t.name = ContactUtils.lookupName(this, t.address);
                out.add(t);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Press-and-hold menu: save as text, delete
    // ------------------------------------------------------------------

    private void showRowMenu(final ConvThread t) {
        AlertDialog d = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setTitle(t.name)
                .setItems(new String[]{"Save as text file", "Delete conversation"}, (x, which) -> {
                    if (which == 0) ConversationExporter.start(this, t.address, t.name);
                    else confirmDelete(t);
                })
                .show();
        MercuryTheme.style(d);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == ConversationExporter.REQ_SAVE_TEXT) {
            ConversationExporter.onSaveLocationChosen(this, res, data);
        }
    }

    // ------------------------------------------------------------------
    // Deleting
    // ------------------------------------------------------------------

    private void confirmDelete(ConvThread t) {
        AlertDialog d = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setTitle("Delete conversation?")
                .setMessage("All texts and pictures with " + t.name
                        + " will be deleted from this phone. This can't be undone.")
                .setPositiveButton("Delete", (x, w) -> deleteThreads(new long[]{t.threadId}))
                .setNegativeButton("Cancel", null)
                .show();
        MercuryTheme.style(d);
    }

    private void confirmDeleteAll() {
        if (threads.isEmpty()) return;
        final int n = threads.size();
        AlertDialog d = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setTitle("Delete ALL conversations?")
                .setMessage("This wipes all " + n + " conversations, every text and picture, "
                        + "from this phone. It can't be undone.")
                .setPositiveButton("Continue", (x, w) -> {
                    // Second, final check: this is permanent.
                    AlertDialog d2 = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                            .setTitle("Are you sure?")
                            .setMessage("Last chance: delete all " + n + " conversations?")
                            .setPositiveButton("Delete everything", (y, z) -> {
                                long[] ids = new long[threads.size()];
                                for (int i = 0; i < ids.length; i++) ids[i] = threads.get(i).threadId;
                                deleteThreads(ids);
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                    MercuryTheme.style(d2);
                })
                .setNegativeButton("Cancel", null)
                .show();
        MercuryTheme.style(d);
    }

    private void deleteThreads(final long[] ids) {
        io.execute(() -> {
            int failed = 0;
            for (long id : ids) {
                try {
                    // Deletes the thread's texts and picture messages together.
                    int rows = getContentResolver().delete(
                            ContentUris.withAppendedId(Telephony.Threads.CONTENT_URI, id), null, null);
                    if (rows <= 0) failed++;
                } catch (Exception e) {
                    failed++;
                }
            }
            final int f = failed;
            main.post(() -> {
                if (isDestroyed()) return;
                if (f == 0) {
                    Toast.makeText(this, ids.length == 1 ? "Conversation deleted"
                            : "All conversations deleted", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, SmsSender.DELETE_REFUSED, Toast.LENGTH_LONG).show();
                }
                load();
            });
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    private class ThreadAdapter extends BaseAdapter {
        @Override public int getCount() { return threads.size(); }
        @Override public Object getItem(int p) { return threads.get(p); }
        @Override public long getItemId(int p) { return threads.get(p).threadId; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(ConversationsActivity.this)
                        .inflate(R.layout.item_conversation, parent, false);
            }
            ConvThread t = threads.get(position);
            TextView name = convertView.findViewById(R.id.convName);
            TextView snippet = convertView.findViewById(R.id.convSnippet);
            TextView date = convertView.findViewById(R.id.convDate);
            name.setText(t.name);
            // Unread conversations: name in the accent colour, snippet in bold.
            name.setTextColor(t.unread ? accent : 0xFFFFFFFF);
            snippet.setTypeface(null, t.unread ? Typeface.BOLD : Typeface.NORMAL);
            snippet.setText(t.snippet);
            date.setTextColor(accent);
            date.setText(DateUtils.getRelativeTimeSpanString(t.date, System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE));
            return convertView;
        }
    }
}
