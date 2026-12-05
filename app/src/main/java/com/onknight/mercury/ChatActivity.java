package com.onknight.mercury;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.os.Handler;
import android.os.Looper;
import android.provider.Telephony;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Thread view: bubbles (texts and pictures), read-aloud, voice dictation, sending SMS and MMS. */
public class ChatActivity extends Activity {

    public static final String EXTRA_ADDRESS = "address";
    public static final String EXTRA_NAME = "name";

    private static final int REQ_AUDIO = 21;
    private static final int REQ_SEND = 22;
    private static final int REQ_PICK_CONTACT = 23;
    private static final int REQ_PICK_IMAGE = 24;

    private static class Msg {
        long id;
        boolean mms;
        String body;
        long date;
        boolean outgoing;
        boolean failed;
        List<Uri> images = new ArrayList<>();
    }

    private final List<Msg> messages = new ArrayList<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private String address;
    private String displayName;
    private ListView listView;
    private EditText input;
    private ImageButton micBtn;
    private TextView title;
    private MessageAdapter adapter;
    private TtsHelper tts;
    private SpeechRecognizer recognizer;
    private boolean listening = false;
    private ContentObserver observer;
    private int accent;
    private int onAccent;
    private Uri pendingImage;      // picture attached to the next message
    private View attachBar;
    private ImageView attachThumb;
    private boolean sendingMms = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);

        title = findViewById(R.id.chatTitle);
        listView = findViewById(R.id.messageList);
        input = findViewById(R.id.inputBox);
        micBtn = findViewById(R.id.btnMic);

        adapter = new MessageAdapter();
        listView.setAdapter(adapter);
        tts = new TtsHelper(this);

        // Accent colour
        accent = MercuryTheme.accent(this);
        onAccent = MercuryTheme.onAccent(accent);
        title.setTextColor(accent);
        input.setBackground(MercuryTheme.input(this, accent));
        micBtn.setBackground(MercuryTheme.navCircle(this, accent));
        MercuryTheme.tint(micBtn, accent);
        TextView sendBtn = findViewById(R.id.btnSend);
        sendBtn.setBackground(MercuryTheme.send(this, accent));
        sendBtn.setTextColor(onAccent);

        ImageButton attachBtn = findViewById(R.id.btnAttach);
        attachBtn.setBackground(MercuryTheme.navCircle(this, accent));
        MercuryTheme.tint(attachBtn, accent);
        attachBtn.setOnClickListener(v -> pickImage());
        attachBar = findViewById(R.id.attachBar);
        attachThumb = findViewById(R.id.attachThumb);
        findViewById(R.id.attachRemove).setOnClickListener(v -> setAttachment(null));

        TextView menuBtn = findViewById(R.id.btnChatMenu);
        menuBtn.setTextColor(accent);
        menuBtn.setOnClickListener(v -> showConversationMenu());

        findViewById(R.id.btnSend).setOnClickListener(v -> sendCurrent());
        micBtn.setOnClickListener(v -> onMicClicked());

        resolveIntent(getIntent());
        if (address == null || address.isEmpty()) {
            promptForNumber();
        } else {
            startThread();
        }
    }

    private void resolveIntent(Intent intent) {
        address = intent.getStringExtra(EXTRA_ADDRESS);
        displayName = intent.getStringExtra(EXTRA_NAME);
        Uri data = intent.getData();
        if (address == null && data != null && data.getScheme() != null) {
            String ssp = data.getSchemeSpecificPart();
            int q = ssp.indexOf('?');
            if (q >= 0) ssp = ssp.substring(0, q);
            ssp = Uri.decode(ssp);
            int comma = ssp.indexOf(',');
            if (comma >= 0) ssp = ssp.substring(0, comma);
            address = ssp.trim();
        }
        String prefill = intent.getStringExtra("sms_body");
        if (prefill == null) prefill = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (prefill != null) input.setText(prefill);
        // A photo shared to Mercury from the gallery or another app
        if (intent.getType() != null && intent.getType().startsWith("image/")) {
            Uri stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) setAttachment(stream);
        }
    }

    // ---------- Picture attachment ----------

    private void pickImage() {
        Intent i;
        if (Build.VERSION.SDK_INT >= 33) {
            i = new Intent(MediaStore.ACTION_PICK_IMAGES);
        } else {
            i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
        }
        try {
            startActivityForResult(i, REQ_PICK_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "No photo picker found", Toast.LENGTH_SHORT).show();
        }
    }

    private void setAttachment(Uri uri) {
        pendingImage = uri;
        attachBar.setVisibility(uri == null ? View.GONE : View.VISIBLE);
        attachThumb.setImageDrawable(null);
        if (uri != null) {
            int size = Math.round(72 * getResources().getDisplayMetrics().density);
            ImageUtil.loadAsync(this, uri, size, size, bmp -> {
                if (bmp != null && uri.equals(pendingImage)) attachThumb.setImageBitmap(bmp);
            });
        }
    }

    /** Opened without a recipient (e.g. the big pill, or a share intent): ask who to text. */
    private void promptForNumber() {
        final EditText et = new EditText(this);
        et.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
        et.setInputType(InputType.TYPE_CLASS_PHONE);
        et.setHint("Phone number");
        et.setTextSize(20);
        AlertDialog dlg = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setTitle("New message")
                .setView(et)
                .setPositiveButton("Start", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (n.isEmpty()) {
                        finish();
                    } else {
                        address = n;
                        startThread();
                    }
                })
                .setNeutralButton("Contacts", (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_PICK,
                            android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
                    startActivityForResult(i, REQ_PICK_CONTACT);
                })
                .setNegativeButton("Cancel", (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
        MercuryTheme.style(dlg);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == ConversationExporter.REQ_SAVE_TEXT) {
            ConversationExporter.onSaveLocationChosen(this, res, data);
            return;
        }
        if (req == REQ_PICK_IMAGE) {
            if (res == RESULT_OK && data != null && data.getData() != null) setAttachment(data.getData());
            return;
        }
        if (req == REQ_PICK_CONTACT) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                try (Cursor c = getContentResolver().query(data.getData(), new String[]{
                        android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                        android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME},
                        null, null, null)) {
                    if (c != null && c.moveToFirst()) {
                        address = c.getString(0);
                        displayName = c.getString(1);
                        startThread();
                        return;
                    }
                }
            }
            finish();
        }
    }

    private void startThread() {
        if (displayName == null || displayName.isEmpty()) {
            displayName = ContactUtils.lookupName(this, address);
        }
        title.setText(displayName);

        observer = new ContentObserver(main) {
            @Override public void onChange(boolean selfChange) { loadMessages(); }
        };
        try {
            getContentResolver().registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer);
            getContentResolver().registerContentObserver(Uri.parse("content://mms"), true, observer);
        } catch (SecurityException ignored) {
        }
        loadMessages();
    }

    private void loadMessages() {
        if (address == null) return;
        io.execute(() -> {
            final List<Msg> loaded = new ArrayList<>();
            try {
                String selection = null;
                String[] args = null;
                long threadId = -1;
                try {
                    threadId = Telephony.Threads.getOrCreateThreadId(this, address);
                } catch (Exception ignored) {
                }
                if (threadId > 0) {
                    selection = Telephony.Sms.THREAD_ID + "=?";
                    args = new String[]{String.valueOf(threadId)};
                } else {
                    selection = Telephony.Sms.ADDRESS + " LIKE ?";
                    args = new String[]{"%" + ContactUtils.last10(address)};
                }
                try (Cursor c = getContentResolver().query(Telephony.Sms.CONTENT_URI,
                        new String[]{Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms._ID},
                        selection, args, Telephony.Sms.DATE + " ASC")) {
                    while (c != null && c.moveToNext()) {
                        Msg m = new Msg();
                        m.body = c.getString(0);
                        m.date = c.getLong(1);
                        int type = c.getInt(2);
                        m.outgoing = type != Telephony.Sms.MESSAGE_TYPE_INBOX;
                        m.failed = type == Telephony.Sms.MESSAGE_TYPE_FAILED;
                        m.id = c.getLong(3);
                        loaded.add(m);
                    }
                }
                // Picture messages in the same conversation
                if (threadId > 0) {
                    try {
                        for (MmsStore.Item it : MmsStore.loadThread(this, threadId)) {
                            Msg m = new Msg();
                            m.mms = true;
                            m.id = it.id;
                            m.body = it.text;
                            m.date = it.dateMs;
                            m.outgoing = it.outgoing;
                            m.failed = it.box == MmsStore.BOX_FAILED;
                            m.images.addAll(it.images);
                            loaded.add(m);
                        }
                    } catch (Exception ignored) {
                        // no MMS access: texts still show
                    }
                    loaded.sort((a, b) -> Long.compare(a.date, b.date));
                }
                if (SmsSender.isDefaultSmsApp(this) && threadId > 0) {
                    ContentValues read = new ContentValues();
                    read.put(Telephony.Sms.READ, 1);
                    read.put(Telephony.Sms.SEEN, 1);
                    getContentResolver().update(Telephony.Sms.CONTENT_URI, read,
                            Telephony.Sms.THREAD_ID + "=? AND " + Telephony.Sms.READ + "=0",
                            new String[]{String.valueOf(threadId)});
                    try {
                        getContentResolver().update(Uri.parse("content://mms"), read,
                                "thread_id=? AND read=0", new String[]{String.valueOf(threadId)});
                    } catch (Exception ignored) {
                    }
                }
            } catch (SecurityException e) {
                main.post(() -> Toast.makeText(this,
                        "Allow SMS permission to see this conversation", Toast.LENGTH_LONG).show());
            } catch (Exception ignored) {
            }
            main.post(() -> {
                if (isDestroyed()) return;
                messages.clear();
                messages.addAll(loaded);
                adapter.notifyDataSetChanged();
                listView.setSelection(Math.max(0, messages.size() - 1));
            });
        });
    }

    private void sendCurrent() {
        String text = input.getText().toString().trim();
        if ((text.isEmpty() && pendingImage == null) || address == null) return;
        if (checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.SEND_SMS}, REQ_SEND);
            return;
        }
        if (pendingImage != null) {
            sendPicture(text);
            return;
        }
        try {
            SmsSender.send(this, address, text);
            input.setText("");
            main.postDelayed(this::loadMessages, 500);
        } catch (Exception e) {
            Toast.makeText(this, "Could not send: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void sendPicture(final String text) {
        if (sendingMms) return;
        sendingMms = true;
        final Uri image = pendingImage;
        final String to = address;
        Toast.makeText(this, "Sending picture…", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            String error = null;
            try {
                MmsSender.send(getApplicationContext(), to, text, image);
            } catch (Exception e) {
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            }
            final String err = error;
            main.post(() -> {
                sendingMms = false;
                if (isDestroyed()) return;
                if (err == null) {
                    input.setText("");
                    setAttachment(null);
                    loadMessages();
                } else {
                    // Keep the picture and text so the user can try again.
                    Toast.makeText(this, "Couldn't send picture: " + err, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    // ---------- Conversation menu (⋮ in the title bar) ----------

    private void showConversationMenu() {
        if (address == null) return;
        AlertDialog d = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setItems(new String[]{"Save conversation as text file", "Delete conversation"},
                        (x, which) -> {
                            if (which == 0) ConversationExporter.start(this, address, displayName);
                            else confirmDeleteConversation();
                        })
                .show();
        MercuryTheme.style(d);
    }

    private void confirmDeleteConversation() {
        AlertDialog d = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setTitle("Delete conversation?")
                .setMessage("All texts and pictures with " + displayName
                        + " will be deleted from this phone. This can't be undone.")
                .setPositiveButton("Delete", (x, w) -> io.execute(() -> {
                    int rows = 0;
                    try {
                        long tid = Telephony.Threads.getOrCreateThreadId(this, address);
                        rows = getContentResolver().delete(android.content.ContentUris.withAppendedId(
                                Telephony.Threads.CONTENT_URI, tid), null, null);
                    } catch (Exception ignored) {
                    }
                    final boolean ok = rows > 0;
                    main.post(() -> {
                        if (ok) {
                            Toast.makeText(this, "Conversation deleted", Toast.LENGTH_SHORT).show();
                            finish();
                        } else {
                            Toast.makeText(this, SmsSender.DELETE_REFUSED, Toast.LENGTH_LONG).show();
                        }
                    });
                }))
                .setNegativeButton("Cancel", null)
                .show();
        MercuryTheme.style(d);
    }

    // ---------- Message actions (press and hold a bubble) ----------

    private void showMessageMenu(final Msg m) {
        List<String> items = new ArrayList<>();
        if (m.body != null && !m.body.isEmpty()) items.add("Copy text");
        items.add("Delete message");
        AlertDialog d = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setItems(items.toArray(new String[0]), (x, which) -> {
                    String choice = items.get(which);
                    if (choice.equals("Copy text")) {
                        ClipboardManager cm = getSystemService(ClipboardManager.class);
                        cm.setPrimaryClip(ClipData.newPlainText("message", m.body));
                        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
                    } else {
                        deleteMessage(m);
                    }
                })
                .show();
        MercuryTheme.style(d);
    }

    private void deleteMessage(final Msg m) {
        io.execute(() -> {
            int rows = 0;
            try {
                if (m.mms) rows = MmsStore.delete(this, m.id);
                else rows = getContentResolver().delete(
                        Uri.withAppendedPath(Telephony.Sms.CONTENT_URI, String.valueOf(m.id)), null, null);
            } catch (Exception ignored) {
            }
            final boolean ok = rows > 0;
            main.post(() -> {
                if (!ok) Toast.makeText(this, SmsSender.DELETE_REFUSED, Toast.LENGTH_LONG).show();
                loadMessages();
            });
        });
    }

    /** Shows a picture full screen; tap anywhere to close. */
    private void showPicture(Uri uri) {
        final ImageView iv = new ImageView(this);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        final AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                .setView(iv)
                .create();
        iv.setOnClickListener(v -> d.dismiss());
        d.show();
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        ImageUtil.loadAsync(this, uri, w, h, bmp -> {
            if (bmp != null) iv.setImageBitmap(bmp);
        });
    }

    /** "3:04 PM" for today, "12/05/26 3:04 PM" for older messages. */
    private static String formatTime(long ms) {
        Calendar now = Calendar.getInstance();
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(ms);
        boolean today = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
                && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR);
        return new SimpleDateFormat(today ? "h:mm a" : "MM/dd/yy h:mm a", Locale.US).format(new Date(ms));
    }

    // ---------- Voice dictation ----------

    private void onMicClicked() {
        if (listening && recognizer != null) {
            recognizer.stopListening();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        startListening();
    }

    private void startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech recognition is not available on this device",
                    Toast.LENGTH_LONG).show();
            return;
        }
        tts.stop();
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    listening = true;
                    micBtn.setColorFilter(0xFFFF5555, PorterDuff.Mode.SRC_IN);
                    Toast.makeText(ChatActivity.this, "Listening…", Toast.LENGTH_SHORT).show();
                }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float rmsdB) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onError(int error) {
                    listening = false;
                    micBtn.clearColorFilter();
                    if (error != SpeechRecognizer.ERROR_NO_MATCH
                            && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        Toast.makeText(ChatActivity.this, "Voice error (" + error + ")",
                                Toast.LENGTH_SHORT).show();
                    }
                }
                @Override public void onResults(Bundle results) {
                    listening = false;
                    micBtn.clearColorFilter();
                    ArrayList<String> r = results.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r != null && !r.isEmpty()) {
                        String cur = input.getText().toString();
                        String add = r.get(0);
                        input.setText(cur.isEmpty() ? add : cur + " " + add);
                        input.setSelection(input.getText().length());
                    }
                }
                @Override public void onPartialResults(Bundle partialResults) { }
                @Override public void onEvent(int eventType, Bundle params) { }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        recognizer.startListening(i);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (req == REQ_AUDIO) {
            if (ok) startListening();
            else Toast.makeText(this, "Microphone permission is needed for voice reply",
                    Toast.LENGTH_LONG).show();
        } else if (req == REQ_SEND && ok) {
            sendCurrent();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (observer != null) getContentResolver().unregisterContentObserver(observer);
        if (tts != null) tts.shutdown();
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        io.shutdownNow();
    }

    // ---------- Adapter ----------

    private class MessageAdapter extends BaseAdapter {
        @Override public int getCount() { return messages.size(); }
        @Override public Object getItem(int p) { return messages.get(p); }
        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(ChatActivity.this)
                        .inflate(R.layout.item_message_bubble, parent, false);
            }
            final Msg m = messages.get(position);
            LinearLayout bubble = convertView.findViewById(R.id.bubble);
            TextView body = convertView.findViewById(R.id.msgBody);
            TextView time = convertView.findViewById(R.id.msgTime);
            ImageButton speak = convertView.findViewById(R.id.msgSpeak);

            body.setText(m.body);
            body.setVisibility(m.body == null || m.body.isEmpty() ? View.GONE : View.VISIBLE);
            time.setText(formatTime(m.date) + (m.failed ? "  ·  Not sent" : ""));

            // Pictures
            LinearLayout images = convertView.findViewById(R.id.msgImages);
            images.removeAllViews();
            images.setVisibility(m.images.isEmpty() ? View.GONE : View.VISIBLE);
            int px = Math.round(220 * getResources().getDisplayMetrics().density);
            for (final Uri img : m.images) {
                final ImageView iv = new ImageView(ChatActivity.this);
                iv.setAdjustViewBounds(true);
                iv.setMaxWidth(px);
                iv.setMaxHeight(px);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setTag(img);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = Math.round(6 * getResources().getDisplayMetrics().density);
                images.addView(iv, lp);
                ImageUtil.loadAsync(ChatActivity.this, img, px, px, bmp -> {
                    if (bmp != null && img.equals(iv.getTag())) iv.setImageBitmap(bmp);
                });
                iv.setOnClickListener(v -> showPicture(img));
                iv.setOnLongClickListener(v -> { showMessageMenu(m); return true; });
            }
            bubble.setOnLongClickListener(v -> { showMessageMenu(m); return true; });
            body.setOnLongClickListener(v -> { showMessageMenu(m); return true; });

            int gravity = m.outgoing ? android.view.Gravity.END : android.view.Gravity.START;
            ((LinearLayout.LayoutParams) bubble.getLayoutParams()).gravity = gravity;
            ((LinearLayout.LayoutParams) time.getLayoutParams()).gravity = gravity;
            if (m.outgoing) bubble.setBackground(MercuryTheme.bubbleOut(ChatActivity.this, accent));
            else bubble.setBackgroundResource(R.drawable.bg_bubble_in);
            body.setTextColor(m.outgoing ? onAccent : 0xFFFFFFFF);
            speak.setColorFilter(m.outgoing ? onAccent : accent, PorterDuff.Mode.SRC_IN);
            final String spoken = (m.body == null || m.body.isEmpty())
                    ? "Picture message" : (m.images.isEmpty() ? m.body : "Picture message. " + m.body);
            speak.setOnClickListener(v -> tts.speak(spoken));
            return convertView;
        }
    }
}
