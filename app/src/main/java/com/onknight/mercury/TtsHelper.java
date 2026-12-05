package com.onknight.mercury;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Wrapper around the native TextToSpeech engine. Requests transient audio focus with
 * ducking while speaking so music/podcasts are lowered, not stopped.
 */
public class TtsHelper {

    private final Context app;
    private final AudioManager audioManager;
    private final AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable onIdle;

    private TextToSpeech tts;
    private volatile boolean ready = false;
    private String pending;
    private AudioFocusRequest focusRequest;

    public TtsHelper(Context ctx) {
        this(ctx, null);
    }

    /** @param onIdle called on the main thread when an utterance finishes, fails, or init fails. */
    public TtsHelper(Context ctx, Runnable onIdle) {
        this.app = ctx.getApplicationContext();
        this.onIdle = onIdle;
        this.audioManager = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        tts = new TextToSpeech(app, status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                tts.setLanguage(Locale.getDefault());
                tts.setAudioAttributes(attrs);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) { }
                    @Override public void onDone(String utteranceId) { finished(); }
                    @Override public void onError(String utteranceId) { finished(); }
                });
                ready = true;
                if (pending != null) {
                    String p = pending;
                    pending = null;
                    speakNow(p);
                }
            } else {
                finished();
            }
        });
    }

    /** Speaks the text, interrupting anything already being spoken (QUEUE_FLUSH). */
    public void speak(String text) {
        if (text == null || text.trim().isEmpty()) return;
        if (!ready) {
            pending = text;
            return;
        }
        speakNow(text);
    }

    private void speakNow(String text) {
        requestFocus();
        if (tts != null) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString());
        }
    }

    public void stop() {
        if (tts != null) tts.stop();
        abandonFocus();
    }

    private void finished() {
        abandonFocus();
        if (onIdle != null) main.post(onIdle);
    }

    private void requestFocus() {
        if (audioManager == null) return;
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .build();
        audioManager.requestAudioFocus(focusRequest);
    }

    private void abandonFocus() {
        if (audioManager != null && focusRequest != null) {
            audioManager.abandonAudioFocusRequest(focusRequest);
            focusRequest = null;
        }
    }

    /** Must be called from onDestroy(). */
    public void shutdown() {
        abandonFocus();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
        ready = false;
    }

    /**
     * One-shot helper for BroadcastReceivers: speaks the text, then shuts the engine down and
     * runs {@code done}. A timeout guarantees {@code done} always runs (receivers have ~10 s).
     */
    public static void speakOnce(Context ctx, String text, Runnable done) {
        final Handler h = new Handler(Looper.getMainLooper());
        final AtomicBoolean finished = new AtomicBoolean(false);
        final TtsHelper[] holder = new TtsHelper[1];
        final Runnable finish = () -> {
            if (finished.compareAndSet(false, true)) {
                if (holder[0] != null) holder[0].shutdown();
                if (done != null) done.run();
            }
        };
        holder[0] = new TtsHelper(ctx, finish);
        h.postDelayed(finish, 9000);
        holder[0].speak(text);
    }
}
