package app.emergency;

import java.nio.*;
import java.util.*;

public class AudioTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    public static void main(String[] args) {
        Set<Integer> unique = new HashSet<>();
        for (Tones tone : Tones.values()) {
            short[] wave = tone.render();
            check(unique.add(Arrays.hashCode(wave)));
            check(wave.length <= Tones.LIMIT && wave[0] == 0 && wave[wave.length - 1] == 0);
            long energy = 0;
            for (short sample : wave) energy += sample * sample;
            check(Math.sqrt(energy / (double) wave.length) > 1000);
        }
        check(unique.size() == 12);
        // Chunked stereo at three common rates, truncated to exactly ten seconds.
        for (int rate : new int[]{44100, 48000, 8000}) {
            AudioClip clip = new AudioClip();
            ByteBuffer block = ByteBuffer.allocate(4 * 1024).order(ByteOrder.nativeOrder());
            for (int i = 0; i < 1024; i++) block.putShort((short) 4000).putShort((short) 2000);
            for (int i = 0; i < rate * 11; i += 1024) {
                block.rewind();
                clip.append(block, rate, 2);
            }
            short[] data = clip.finish();
            check(clip.full() && data.length == 160000 && data[100] == 3000);
            check(data[0] == 0 && data[data.length - 1] == 0);
        }
        AudioClip silent = new AudioClip();
        silent.append(ByteBuffer.allocate(6400), 16000, 1);
        try {
            silent.finish();
            throw new AssertionError("Silent clip was accepted");
        } catch (IllegalArgumentException expected) { }
        System.out.println("Audio tests passed");
    }
}
