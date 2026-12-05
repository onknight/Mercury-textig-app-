package com.onknight.mercury;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.telephony.SmsManager;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Sends a picture message: shrinks the photo to the carrier's size limit, builds the MMS PDU,
 * stores it in the Outbox and hands it to Android. {@link Result} moves it to Sent or Failed.
 */
public final class MmsSender {

    private static final String ACTION_SENT = "com.onknight.mercury.MMS_SENT";
    private static final String EXTRA_MSG_URI = "msg_uri";
    private static final String EXTRA_FILE = "file";
    private static final int DEFAULT_MAX_BYTES = 300 * 1024;

    private MmsSender() { }

    private static SmsManager smsManager(Context ctx) {
        return Build.VERSION.SDK_INT >= 31 ? ctx.getSystemService(SmsManager.class) : SmsManager.getDefault();
    }

    /** Largest MMS the carrier accepts, minus room for headers and text. */
    static int maxImageBytes(Context ctx) {
        int max = DEFAULT_MAX_BYTES;
        try {
            Bundle cfg = smsManager(ctx).getCarrierConfigValues();
            int carrier = cfg.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, 0);
            if (carrier > 0) max = carrier;
        } catch (Exception ignored) {
        }
        return (int) (Math.min(max, 1024 * 1024) * 0.85);
    }

    /**
     * Must run off the main thread (it decodes and compresses the photo).
     * @throws Exception with a readable message when the picture can't be prepared or sent
     */
    public static void send(Context ctx, String address, String text, Uri image) throws Exception {
        List<MmsPdu.Part> parts = new ArrayList<>();
        if (image != null) {
            byte[] jpeg = compress(ctx, image, maxImageBytes(ctx));
            parts.add(new MmsPdu.Part("image/jpeg", "image.jpg", jpeg));
        }
        if (text != null && !text.trim().isEmpty()) {
            parts.add(new MmsPdu.Part("text/plain", "text.txt",
                    text.trim().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        }
        if (parts.isEmpty()) return;

        String trId = "M" + Long.toHexString(System.currentTimeMillis())
                + Integer.toHexString((int) (Math.random() * 0xFFFF));
        byte[] pdu = MmsPdu.encodeSendReq(address, trId, parts);

        String name = "send_" + trId + ".pdu";
        File f = MmsFileProvider.file(ctx, name);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(pdu);
        }

        Uri msg = null;
        if (SmsSender.isDefaultSmsApp(ctx)) {
            try {
                msg = MmsStore.save(ctx, MmsStore.BOX_OUTBOX, address, parts, trId, null);
            } catch (Exception ignored) {
                // still send it
            }
        }

        Intent done = new Intent(ACTION_SENT).setClass(ctx, Result.class);
        if (msg != null) done.putExtra(EXTRA_MSG_URI, msg.toString());
        done.putExtra(EXTRA_FILE, name);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, trId.hashCode(), done,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        smsManager(ctx).sendMultimediaMessage(ctx, MmsFileProvider.uriFor(ctx, name), null, null, pi);
    }

    /** Sends the "retrieved" acknowledgement for a downloaded message (no result needed). */
    static void sendNotifyResp(Context ctx, String transactionId) {
        try {
            String name = "ack_" + System.currentTimeMillis() + ".pdu";
            try (FileOutputStream out = new FileOutputStream(MmsFileProvider.file(ctx, name))) {
                out.write(MmsPdu.encodeNotifyResp(transactionId));
            }
            smsManager(ctx).sendMultimediaMessage(ctx, MmsFileProvider.uriFor(ctx, name), null, null, null);
        } catch (Exception ignored) {
            // the carrier may re-send the notification; harmless
        }
    }

    // ------------------------------------------------------------------
    // Photo shrinking
    // ------------------------------------------------------------------

    static byte[] compress(Context ctx, Uri uri, int maxBytes) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        if (o.outWidth <= 0) throw new Exception("That file isn't a picture Mercury can read");

        int rotation = 0;
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in != null) {
                int ori = new ExifInterface(in).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (ori == ExifInterface.ORIENTATION_ROTATE_90) rotation = 90;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_180) rotation = 180;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_270) rotation = 270;
            }
        } catch (Exception ignored) {
        }

        int longest = 1600;
        while (true) {
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= longest) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                bmp = BitmapFactory.decodeStream(in, null, d);
            }
            if (bmp == null) throw new Exception("Couldn't open that picture");

            float scale = Math.min(1f, longest / (float) Math.max(bmp.getWidth(), bmp.getHeight()));
            Matrix m = new Matrix();
            m.postScale(scale, scale);
            if (rotation != 0) m.postRotate(rotation);
            Bitmap scaled = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
            if (scaled != bmp) bmp.recycle();

            for (int q = 85; q >= 40; q -= 15) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, q, bos);
                if (bos.size() <= maxBytes) {
                    scaled.recycle();
                    return bos.toByteArray();
                }
            }
            scaled.recycle();
            if (longest <= 320) throw new Exception("That picture is too large to send");
            longest = longest * 3 / 4;
        }
    }

    // ------------------------------------------------------------------
    // Send result
    // ------------------------------------------------------------------

    /** Android reports here whether the picture message went out. */
    public static class Result extends BroadcastReceiver {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            boolean ok = getResultCode() == android.app.Activity.RESULT_OK;
            String msg = intent.getStringExtra(EXTRA_MSG_URI);
            if (msg != null) {
                MmsStore.setBox(ctx, Uri.parse(msg), ok ? MmsStore.BOX_SENT : MmsStore.BOX_FAILED);
            }
            String file = intent.getStringExtra(EXTRA_FILE);
            if (file != null) MmsFileProvider.file(ctx, file).delete();
            if (!ok) {
                Toast.makeText(ctx, "Picture message failed to send (error " + getResultCode()
                        + "). Check mobile data is on.", Toast.LENGTH_LONG).show();
            }
        }
    }
}
