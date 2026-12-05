package com.onknight.mercury;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Hands raw MMS PDU files to Android's MMS service: it reads our outgoing PDUs from here
 * and writes downloaded ones here. Files live in the app's cache/mms folder.
 */
public class MmsFileProvider extends ContentProvider {

    public static final String AUTHORITY = "com.onknight.mercury.mmsfiles";

    /** Packages that may host the MMS service, depending on the phone. */
    private static final String[] MMS_SERVICE_PACKAGES = {
            "com.android.phone", "com.android.mms.service", "com.android.providers.telephony"
    };

    public static File dir(Context ctx) {
        File d = new File(ctx.getCacheDir(), "mms");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File file(Context ctx, String name) {
        return new File(dir(ctx), name);
    }

    /** A content URI for the file, readable and writable by the system MMS service. */
    public static Uri uriFor(Context ctx, String name) {
        Uri uri = new Uri.Builder().scheme("content").authority(AUTHORITY).path(name).build();
        for (String pkg : MMS_SERVICE_PACKAGES) {
            try {
                ctx.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
                // package not present on this phone
            }
        }
        return uri;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null || name.contains("/") || name.contains("..")) {
            throw new FileNotFoundException("bad name");
        }
        File f = file(getContext(), name);
        int m = mode.contains("w")
                ? ParcelFileDescriptor.MODE_WRITE_ONLY | ParcelFileDescriptor.MODE_CREATE
                  | ParcelFileDescriptor.MODE_TRUNCATE
                : ParcelFileDescriptor.MODE_READ_ONLY;
        return ParcelFileDescriptor.open(f, m);
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return "application/vnd.wap.mms-message"; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
