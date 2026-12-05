package com.onknight.mercury;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Down-sampled bitmap loading off the main thread, plus a generated initials avatar. */
public final class ImageUtil {

    public interface Callback {
        void onLoaded(Bitmap bitmap); // null if the image could not be read
    }

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private ImageUtil() { }

    public static void loadAsync(final Context ctx, final Uri uri, final int reqW, final int reqH,
                                 final Callback cb) {
        final Context app = ctx.getApplicationContext();
        POOL.execute(() -> {
            final Bitmap bmp = decode(app, uri, reqW, reqH);
            MAIN.post(() -> cb.onLoaded(bmp));
        });
    }

    private static Bitmap decode(Context ctx, Uri uri, int reqW, int reqH) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while ((o.outWidth / (sample * 2)) >= reqW && (o.outHeight / (sample * 2)) >= reqH) {
                sample *= 2;
            }
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                return BitmapFactory.decodeStream(in, null, o2);
            }
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** Dark tile with the contact's initials in cyan, used when a contact has no photo. */
    public static Bitmap initialsBitmap(String name, int sizePx) {
        return initialsBitmap(name, sizePx, MercuryTheme.DEFAULT_ACCENT);
    }

    /** Same, with the initials drawn in the given colour (the user's accent). */
    public static Bitmap initialsBitmap(String name, int sizePx, int color) {
        Bitmap b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF1E1E2A);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(sizePx * 0.42f);
        String initials = initials(name);
        float y = sizePx / 2f - (p.descent() + p.ascent()) / 2f;
        c.drawText(initials, sizePx / 2f, y, p);
        return b;
    }

    private static String initials(String name) {
        if (name == null) return "?";
        String t = name.trim();
        if (t.isEmpty()) return "?";
        String[] parts = t.split("\\s+");
        String a = parts[0].substring(0, 1).toUpperCase();
        if (parts.length > 1) return a + parts[parts.length - 1].substring(0, 1).toUpperCase();
        return a;
    }
}
