package app.emergency;

import android.media.*;
import android.os.SystemClock;
import java.util.function.BooleanSupplier;

/** One local chime at a time. Never writes global audio settings. */
final class Sound {
    private final Assistant app;
    private AudioTrack track;
    private long owner;
    private final short[] tone = new short[24000];

    Sound(Assistant app) {
        this.app = app;
        for (int i = 0; i < tone.length; i++) {
            double t = (i % 6000) / 16000.0;
            double hz = i < 6000 ? 659.25 : 880;
            if (i < 12000) tone[i] = (short) (18000 * Math.min(1, 70 * t)
                    * Math.exp(-12 * t) * Math.sin(2 * Math.PI * hz * t));
        }
    }
    void stop(long id) { if (id == owner) stop(); }
    void stop() {
        if (track == null) return;
        track.release();
        track = null;
    }

    boolean play(long id, boolean brief, BooleanSupplier valid) {
        stop();
        if (!valid.getAsBoolean() || app.soundIssue() != null) return false;
        owner = id;
        boolean gradual = app.prefs.getBoolean("gradual", true);
        try {
            AudioTrack player = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(tone.length * 2).build();
            track = player;
            if (player.write(tone, 0, tone.length) != tone.length
                    || player.setLoopPoints(0, tone.length, -1) != AudioTrack.SUCCESS) {
                stop();
                return false;
            }
            player.setVolume(gradual ? .12f : .8f);
            player.play();
            long start = SystemClock.elapsedRealtime();
            if (brief) app.ui.postDelayed(() -> { if (track == player) stop(); }, RepeatCalls.SHORT_MS);
            app.ui.postDelayed(new Runnable() {
                public void run() {
                    if (track != player) return;
                    long elapsed = SystemClock.elapsedRealtime() - start;
                    if (!valid.getAsBoolean() || app.soundIssue() != null
                            || (brief && elapsed >= RepeatCalls.SHORT_MS)) { stop(); return; }
                    if (gradual && elapsed < 6500) player.setVolume(Math.min(.8f, .12f + elapsed / 8000f));
                    app.ui.postDelayed(this, 250);
                }
            }, 250);
            return true;
        } catch (RuntimeException e) { stop(); return false; }
    }
}
