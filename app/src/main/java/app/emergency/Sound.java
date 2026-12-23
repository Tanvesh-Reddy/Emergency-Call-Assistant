package app.emergency;

import android.media.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import android.os.SystemClock;
import java.util.function.BooleanSupplier;

/** One local chime at a time. Never writes global audio settings. */
final class Sound {
    private final Assistant app;
    private AudioTrack track;
    private long owner;
    private final short[] fallback = Tones.CLASSIC.render();
    private volatile short[] active = fallback;
    private volatile String label = Tones.CLASSIC.label;
    static final String CUSTOM = "My sound";

    Sound(Assistant app) {
        this.app = app;
        app.worker.post(() -> {
            String selected = app.prefs.getString("tone", Tones.CLASSIC.label);
            try {
                if (CUSTOM.equals(selected)) {
                    active = AudioImport.load(app);
                    label = CUSTOM;
                } else {
                    for (Tones t : Tones.values()) if (t.label.equals(selected)) {
                        active = t == Tones.CLASSIC ? fallback : t.render();
                        label = t.label;
                    }
                }
            } catch (Exception e) {
                reset();
                app.prefs.edit().remove("tone").apply();
                app.ui.post(() -> app.toast(app.text(R.string.missing_sound)));
            }
            app.ui.post(app::changed);
        });
    }

    // Tone identifiers remain stable across language changes and upgrades.
    private static final int[] LABELS = {
        R.string.tone_classic,
        R.string.tone_dew,
        R.string.tone_harbor,
        R.string.tone_orbit,
        R.string.tone_wood,
        R.string.tone_rise,
        R.string.tone_glass,
        R.string.tone_pulse,
        R.string.tone_lantern,
        R.string.tone_summit,
        R.string.tone_signal,
        R.string.tone_bloom
    };
    String display(String id) {
        for (Tones tone : Tones.values())
            if (tone.label.equals(id)) return app.text(LABELS[tone.ordinal()]);
        return app.text(R.string.my_sound);
    }
    String displayName() { return display(name()); }

    String name() { return label; }

    void select(String name, short[] samples, Runnable done) {
        app.worker.post(() -> {
            try {
                if (CUSTOM.equals(name)) AudioImport.save(app, samples);
                else AudioImport.remove(app);
                app.prefs.edit().putString("tone", name).remove("probeRoute").putBoolean("heard", true).apply();
                active = samples;
                label = name;
                app.ui.post(done);
            } catch (Exception e) {
                app.ui.post(() -> app.toast(app.text(R.string.save_failed)));
            }
        });
    }

    void reset() {
        active = fallback;
        label = Tones.CLASSIC.label;
        AudioImport.remove(app);
    }

    boolean playing() { return track != null; }

    void stop(long id) { if (id == owner) stop(); }
    void stop() {
        if (track == null) return;
        track.release();
        track = null;
    }

    boolean play(long id, boolean brief, BooleanSupplier valid) {
        return play(id, brief, valid, active);
    }

    boolean play(long id, boolean brief, BooleanSupplier valid, short[] tone) {
        if (!valid.getAsBoolean() || app.soundIssue() != null) return false;
        stop();
        owner = id;
        boolean gradual = app.prefs.getBoolean("gradual", true);
        try {
            AudioTrack player = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(Tones.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(tone.length * 2).build();
            track = player;
            ByteBuffer pcm = ByteBuffer.allocate(tone.length * 2).order(ByteOrder.nativeOrder());
            pcm.asShortBuffer().put(tone);
            if (player.write(pcm, pcm.capacity(), AudioTrack.WRITE_BLOCKING) != pcm.capacity()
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
