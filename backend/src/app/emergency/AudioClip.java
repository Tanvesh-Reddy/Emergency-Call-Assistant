package app.emergency;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Downmix signed PCM16 to a fixed-size alert. Average input frames when downsampling. */
final class AudioClip {
    private final short[] out = new short[Tones.LIMIT];
    private int size, phase, count;
    private long sum;

    boolean full() { return size == out.length; }

    void append(ByteBuffer pcm, int rate, int channels) {
        if (rate < 8000 || rate > 384000 || channels < 1 || channels > 8)
            throw new IllegalArgumentException("Unsupported audio format");
        pcm.order(ByteOrder.nativeOrder());
        while (!full() && pcm.remaining() >= 2 * channels) {
            for (int i = 0; i < channels; i++) sum += pcm.getShort();
            count += channels;
            phase += Tones.RATE;
            if (phase >= rate) {
                short value = (short) (sum / count);
                while (phase >= rate && !full()) {
                    out[size++] = value;
                    phase -= rate;
                }
                sum = count = 0;
            }
        }
    }

    short[] finish() {
        if (size < Tones.RATE / 10) throw new IllegalArgumentException("Audio too short");
        short[] result = Arrays.copyOf(out, size);
        for (int i = 0; i < 80; i++) {
            result[i] = (short) (result[i] * i / 80);
            result[size-1-i] = (short) (result[size-1-i] * i / 80);
        }
        int peak = 0;
        for (short sample : result) peak = Math.max(peak, Math.abs((int) sample));
        if (peak < 64) throw new IllegalArgumentException("Silent audio");
        return result;
    }
}
