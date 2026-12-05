package com.onknight.mercury;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.Telephony;
import android.view.DragEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Speed-dial home screen: 12 contact tiles, wallpaper, and the bottom navigation. */
public class MainActivity extends Activity {

    private static final int REQ_ROLE = 1;
    private static final int REQ_PERMS = 2;
    private static final int REQ_WALLPAPER = 3;
    private static final int REQ_BROWSE_CONTACT = 4;
    private static final int REQ_SLOT_CONTACT = 5;
    private static final int REQ_SLOT_PHOTO = 6;
    private static final int REQ_NEW_MSG_CONTACT = 7;

    private SlotStorageHelper store;
    private List<ContactSlot> slots;
    private GridLayout grid;
    private ImageView wallpaper;
    private View editBar;
    private boolean editMode = false;
    private int pendingSlot = -1;
    private AlertDialog editDialog;
    private int accent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        store = new SlotStorageHelper(this);
        slots = store.loadSlots();
        grid = findViewById(R.id.slotGrid);
        wallpaper = findViewById(R.id.wallpaper);
        editBar = findViewById(R.id.editBar);

        Switch autoRead = findViewById(R.id.autoReadSwitch);
        autoRead.setChecked(store.isAutoRead());
        autoRead.setOnCheckedChangeListener((b, on) -> {
            store.setAutoRead(on);
            Toast.makeText(this, on ? "Incoming texts will be read aloud"
                    : "Auto-read off", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.primaryPill).setOnClickListener(v -> showNewMessageChooser());
        findViewById(R.id.btnContacts).setOnClickListener(v -> pickPhoneContact(REQ_BROWSE_CONTACT));
        findViewById(R.id.btnConversations).setOnClickListener(v ->
                startActivity(new Intent(this, ConversationsActivity.class)));
        findViewById(R.id.btnWallpaper).setOnClickListener(v -> showWallpaperChooser());
        findViewById(R.id.btnEdit).setOnClickListener(v -> toggleEditMode());

        loadWallpaper();
        applyTheme();
        buildGrid();

        if (savedInstanceState == null) requestDefaultSmsRole();
    }

    // ------------------------------------------------------------------
    // Default SMS role + runtime permissions (role first, then permissions)
    // ------------------------------------------------------------------

    private void requestDefaultSmsRole() {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager rm = getSystemService(RoleManager.class);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS)
                    && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS), REQ_ROLE);
                return;
            }
        } else if (!getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(this))) {
            Intent i = new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT);
            i.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, getPackageName());
            startActivityForResult(i, REQ_ROLE);
            return;
        }
        requestRuntimePermissions();
    }

    private void requestRuntimePermissions() {
        List<String> needed = new ArrayList<>();
        String[] wanted = {
                Manifest.permission.READ_SMS,
                Manifest.permission.SEND_SMS,
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.RECEIVE_MMS,
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.RECORD_AUDIO
        };
        for (String p : wanted) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) needed.add(p);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) requestPermissions(needed.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_PERMS) buildGrid(); // contact photos may now be readable
    }

    // ------------------------------------------------------------------
    // Accent colour (title, pill, nav buttons, switch; tiles in bindSlot)
    // ------------------------------------------------------------------

    private void applyTheme() {
        accent = store.getAccentColor();
        int on = MercuryTheme.onAccent(accent);

        MercuryTheme.accentText(findViewById(R.id.title), accent, true);
        findViewById(R.id.primaryPill).setBackground(MercuryTheme.pill(this, accent));
        MercuryTheme.tint(findViewById(R.id.pillIcon), on);
        ((TextView) findViewById(R.id.pillText)).setTextColor(on);

        int[] nav = {R.id.btnContacts, R.id.btnConversations, R.id.btnWallpaper, R.id.btnEdit};
        for (int id : nav) {
            ImageButton b = findViewById(id);
            b.setBackground(MercuryTheme.navCircle(this, accent));
            MercuryTheme.tint(b, accent);
        }
        MercuryTheme.tintSwitch(findViewById(R.id.autoReadSwitch), accent);
    }

    private void showColorPicker() {
        ColorPickerDialog.show(this, store.getAccentColor(), color -> {
            store.setAccentColor(color);
            applyTheme();
            buildGrid();
        });
    }

    // ------------------------------------------------------------------
    // Grid
    // ------------------------------------------------------------------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void buildGrid() {
        grid.removeAllViews();
        grid.setClipChildren(false);
        LayoutInflater inf = getLayoutInflater();
        for (int i = 0; i < SlotStorageHelper.SLOT_COUNT; i++) {
            View v = inf.inflate(R.layout.item_contact_slot, grid, false);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(i / 3), GridLayout.spec(i % 3, 1f));
            lp.width = 0;
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            v.setLayoutParams(lp);
            bindSlot(v, i);
            grid.addView(v);
        }
    }

    private void bindSlot(final View v, final int index) {
        final ContactSlot s = slots.get(index);
        View frame = v.findViewById(R.id.tileFrame);
        final ImageView photo = v.findViewById(R.id.slotPhoto);
        ImageView plus = v.findViewById(R.id.slotPlus);
        TextView name = v.findViewById(R.id.slotName);
        TextView badge = v.findViewById(R.id.slotBadge);

        // Rounded-square clip so the photo follows the glowing border.
        frame.setClipToOutline(true);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
            }
        });

        badge.setBackground(MercuryTheme.badge(this, accent));
        badge.setTextColor(accent);
        MercuryTheme.tint(plus, MercuryTheme.dim(accent));

        if (s.isEmpty()) {
            frame.setBackground(MercuryTheme.tileEmpty(this, accent));
            photo.setImageDrawable(null);
            plus.setVisibility(View.VISIBLE);
            name.setVisibility(View.INVISIBLE);
            name.setText(" \n ");
            badge.setVisibility(View.GONE);
        } else {
            frame.setBackground(MercuryTheme.tileBorder(this, accent));
            plus.setVisibility(View.GONE);
            name.setVisibility(View.VISIBLE);
            name.setText(s.name);
            photo.setImageBitmap(ImageUtil.initialsBitmap(s.name, dp(84), accent));
            if (s.photoUri != null) {
                final String key = s.photoUri;
                photo.setTag(key);
                ImageUtil.loadAsync(this, Uri.parse(key), dp(84), dp(84), bmp -> {
                    if (bmp != null && key.equals(photo.getTag())) photo.setImageBitmap(bmp);
                });
            }
            String b = badgeFor(s.channel);
            badge.setVisibility(b == null ? View.GONE : View.VISIBLE);
            if (b != null) badge.setText(b);
        }
        v.setAlpha(editMode ? 0.85f : 1f);

        v.setOnClickListener(x -> {
            if (editMode || s.isEmpty()) showEditDialog(index);
            else launchSlot(s);
        });
        v.setOnLongClickListener(x -> {
            if (editMode && !s.isEmpty()) {
                ClipData cd = ClipData.newPlainText("slot", String.valueOf(index));
                x.startDragAndDrop(cd, new View.DragShadowBuilder(x), index, 0);
            } else {
                showEditDialog(index);
            }
            return true;
        });
        v.setOnDragListener((target, event) -> {
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    return true;
                case DragEvent.ACTION_DRAG_ENTERED:
                    target.setAlpha(0.5f);
                    return true;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    target.setAlpha(editMode ? 0.85f : 1f);
                    return true;
                case DragEvent.ACTION_DROP:
                    int from;
                    try {
                        from = Integer.parseInt(event.getClipData().getItemAt(0).getText().toString());
                    } catch (Exception e) {
                        return false;
                    }
                    if (from != index) {
                        ContactSlot tmp = slots.get(from);
                        slots.set(from, slots.get(index));
                        slots.set(index, tmp);
                        store.saveSlots(slots);
                        target.post(this::buildGrid);
                    }
                    return true;
                default:
                    return true;
            }
        });
    }

    private static String badgeFor(String channel) {
        if (ContactSlot.CH_WHATSAPP.equals(channel)) return "W";
        if (ContactSlot.CH_MESSENGER.equals(channel)) return "M";
        if (ContactSlot.CH_SIGNAL.equals(channel)) return "S";
        if (ContactSlot.CH_TELEGRAM.equals(channel)) return "T";
        return null;
    }

    private void toggleEditMode() {
        editMode = !editMode;
        editBar.setVisibility(editMode ? View.VISIBLE : View.GONE);
        ((ImageButton) findViewById(R.id.btnEdit)).setAlpha(editMode ? 0.6f : 1f);
        buildGrid();
        Toast.makeText(this, editMode ? R.string.edit_mode_on : R.string.edit_mode_off,
                Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------
    // Launching a contact's preferred channel
    // ------------------------------------------------------------------

    private void launchSlot(ContactSlot s) {
        String ch = s.channel == null ? ContactSlot.CH_SMS : s.channel;
        try {
            switch (ch) {
                case ContactSlot.CH_WHATSAPP: {
                    String clean = ContactUtils.digitsOnly(s.number);
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/" + clean)));
                    return;
                }
                case ContactSlot.CH_MESSENGER: {
                    Intent i = getPackageManager().getLaunchIntentForPackage("com.facebook.orca");
                    if (i != null) {
                        startActivity(i);
                        return;
                    }
                    Toast.makeText(this, "Messenger isn't installed – using SMS",
                            Toast.LENGTH_SHORT).show();
                    break;
                }
                case ContactSlot.CH_SIGNAL: {
                    String clean = ContactUtils.plusDigits(s.number);
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("sgnl://signal.me/#p/" + clean)));
                    return;
                }
                case ContactSlot.CH_TELEGRAM: {
                    // Opens the chat for a phone number saved in Telegram (country code needed).
                    String clean = ContactUtils.digitsOnly(s.number);
                    Intent tg = new Intent(Intent.ACTION_VIEW,
                            Uri.parse("tg://resolve?phone=" + clean));
                    if (tg.resolveActivity(getPackageManager()) == null) {
                        tg = new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/+" + clean));
                    }
                    startActivity(tg);
                    return;
                }
                default:
                    break;
            }
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "That app isn't installed – using SMS", Toast.LENGTH_SHORT).show();
        }
        openChat(s.number, s.name);
    }

    private void openChat(String number, String name) {
        Intent i = new Intent(this, ChatActivity.class);
        i.putExtra(ChatActivity.EXTRA_ADDRESS, number);
        i.putExtra(ChatActivity.EXTRA_NAME, name);
        startActivity(i);
    }

    // ------------------------------------------------------------------
    // Pickers
    // ------------------------------------------------------------------

    private void pickPhoneContact(int requestCode) {
        Intent i = new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        try {
            startActivityForResult(i, requestCode);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No contacts app found", Toast.LENGTH_SHORT).show();
        }
    }

    private void pickImage(int requestCode) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(i, requestCode);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No image picker found", Toast.LENGTH_SHORT).show();
        }
    }

    private void showNewMessageChooser() {
        AlertDialog chooser = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setTitle("New message")
                .setItems(new String[]{"Choose a contact", "Enter a number"}, (d, which) -> {
                    if (which == 0) {
                        pickPhoneContact(REQ_NEW_MSG_CONTACT);
                    } else {
                        startActivity(new Intent(this, ChatActivity.class)); // asks for a number
                    }
                })
                .show();
        MercuryTheme.style(chooser);
    }

    private void showWallpaperChooser() {
        AlertDialog dlg = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setTitle("Wallpaper & colors")
                .setItems(new String[]{
                                "Choose wallpaper from gallery",
                                "Reset to default Mercury wallpaper",
                                "Change accent color",
                                "Reset accent to Mercury cyan"},
                        (d, which) -> {
                            if (which == 0) {
                                pickImage(REQ_WALLPAPER);
                            } else if (which == 1) {
                                store.setWallpaperUri(null);
                                loadWallpaper();
                            } else if (which == 2) {
                                showColorPicker();
                            } else {
                                store.setAccentColor(MercuryTheme.DEFAULT_ACCENT);
                                applyTheme();
                                buildGrid();
                            }
                        })
                .show();
        MercuryTheme.style(dlg);
    }

    private void loadWallpaper() {
        String u = store.getWallpaperUri();
        if (u == null) {
            wallpaper.setImageResource(R.drawable.mercury_wallpaper);
            return;
        }
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        ImageUtil.loadAsync(this, Uri.parse(u), w, h, bmp -> {
            if (bmp != null) {
                wallpaper.setImageBitmap(bmp);
            } else {
                wallpaper.setImageResource(R.drawable.mercury_wallpaper);
                Toast.makeText(this, "Couldn't load your wallpaper – using default",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ------------------------------------------------------------------
    // Quick-edit dialog
    // ------------------------------------------------------------------

    private void showEditDialog(final int index) {
        final ContactSlot s = slots.get(index);
        View dv = getLayoutInflater().inflate(R.layout.dialog_edit_slot, null);
        TextView contact = dv.findViewById(R.id.dlgContact);
        contact.setText(s.isEmpty() ? "Empty slot" : s.name + "\n" + s.number);

        // Accent colour inside the dialog
        int on = MercuryTheme.onAccent(accent);
        ((TextView) dv.findViewById(R.id.dlgTitle)).setTextColor(accent);
        ((TextView) dv.findViewById(R.id.dlgChannelLabel)).setTextColor(accent);
        for (int id : new int[]{R.id.dlgPickContact, R.id.dlgPickPhoto}) {
            TextView b = dv.findViewById(id);
            b.setBackground(MercuryTheme.pill(this, accent));
            b.setTextColor(on);
        }
        TextView clear = dv.findViewById(R.id.dlgClear);
        clear.setBackground(MercuryTheme.tileBorder(this, accent));
        clear.setTextColor(accent);
        for (int id : new int[]{R.id.chSms, R.id.chWhatsapp, R.id.chMessenger, R.id.chSignal, R.id.chTelegram}) {
            MercuryTheme.tintCheck(dv.findViewById(id), accent);
        }

        RadioGroup rg = dv.findViewById(R.id.dlgChannels);
        switch (s.channel == null ? "" : s.channel) {
            case ContactSlot.CH_WHATSAPP: rg.check(R.id.chWhatsapp); break;
            case ContactSlot.CH_MESSENGER: rg.check(R.id.chMessenger); break;
            case ContactSlot.CH_SIGNAL: rg.check(R.id.chSignal); break;
            case ContactSlot.CH_TELEGRAM: rg.check(R.id.chTelegram); break;
            default: rg.check(R.id.chSms); break;
        }
        rg.setOnCheckedChangeListener((g, id) -> {
            if (id == R.id.chWhatsapp) s.channel = ContactSlot.CH_WHATSAPP;
            else if (id == R.id.chMessenger) s.channel = ContactSlot.CH_MESSENGER;
            else if (id == R.id.chSignal) s.channel = ContactSlot.CH_SIGNAL;
            else if (id == R.id.chTelegram) s.channel = ContactSlot.CH_TELEGRAM;
            else s.channel = ContactSlot.CH_SMS;
            store.saveSlots(slots);
            buildGrid();
        });

        dv.findViewById(R.id.dlgPickContact).setOnClickListener(v -> {
            pendingSlot = index;
            editDialog.dismiss();
            pickPhoneContact(REQ_SLOT_CONTACT);
        });
        dv.findViewById(R.id.dlgPickPhoto).setOnClickListener(v -> {
            if (s.isEmpty()) {
                Toast.makeText(this, "Pick a contact first", Toast.LENGTH_SHORT).show();
                return;
            }
            pendingSlot = index;
            editDialog.dismiss();
            pickImage(REQ_SLOT_PHOTO);
        });
        dv.findViewById(R.id.dlgClear).setOnClickListener(v -> {
            slots.set(index, new ContactSlot());
            store.saveSlots(slots);
            buildGrid();
            editDialog.dismiss();
        });

        editDialog = new AlertDialog.Builder(this, R.style.Theme_Mercury_Dialog)
                .setView(dv)
                .create();
        editDialog.show();
        MercuryTheme.style(editDialog);
    }

    // ------------------------------------------------------------------
    // Activity results
    // ------------------------------------------------------------------

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_ROLE) {
            requestRuntimePermissions(); // role first, then permissions
            return;
        }
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();

        switch (req) {
            case REQ_WALLPAPER:
                persist(uri, data);
                store.setWallpaperUri(uri.toString());
                loadWallpaper();
                break;

            case REQ_BROWSE_CONTACT:
            case REQ_NEW_MSG_CONTACT: {
                String[] c = readPhoneRow(uri);
                if (c != null) openChat(c[1], c[0]);
                break;
            }

            case REQ_SLOT_CONTACT: {
                String[] c = readPhoneRow(uri);
                if (c != null && pendingSlot >= 0) {
                    ContactSlot s = slots.get(pendingSlot);
                    s.name = c[0] == null ? c[1] : c[0];
                    s.number = c[1];
                    if (!s.customPhoto) s.photoUri = c[2];
                    store.saveSlots(slots);
                    buildGrid();
                }
                pendingSlot = -1;
                break;
            }

            case REQ_SLOT_PHOTO:
                if (pendingSlot >= 0) {
                    persist(uri, data);
                    ContactSlot s = slots.get(pendingSlot);
                    s.photoUri = uri.toString();
                    s.customPhoto = true;
                    store.saveSlots(slots);
                    buildGrid();
                }
                pendingSlot = -1;
                break;

            default:
                break;
        }
    }

    private void persist(Uri uri, Intent data) {
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
            // some providers don't offer persistable grants
        }
    }

    /** @return {name, number, photoUri} or null */
    private String[] readPhoneRow(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_URI}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return new String[]{c.getString(0), c.getString(1), c.getString(2)};
            }
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't read that contact", Toast.LENGTH_SHORT).show();
        }
        return null;
    }
}
