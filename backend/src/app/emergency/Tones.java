package app.emergency;

/** Original mono motifs, synthesized once when selected. Each step is a MIDI note or a rest. */
enum Tones {
    CLASSIC("Classic", 375, 12, 0, 76,81,0,0),
    DEW("Morning dew", 260, 7, .23, 76,79,83,86,0,0,0),
    HARBOR("Harbor bell", 540, 5, .45, 62,69,62,0),
    ORBIT("Orbit", 165, 6, .16, 69,76,81,76,69,0,0,0),
    WOOD("Wood blocks", 180, 22, .52, 72,67,0,72,76,0,0,0),
    RISE("Daybreak", 305, 4, .11, 64,68,71,76,0,0),
    GLASS("Sea glass", 320, 10, .35, 88,83,0,86,81,0),
    PULSE("Double pulse", 185, 2, .22, 79,79,0,0,79,79,0,0,0),
    LANTERN("Lantern", 460, 5, .07, 69,73,71,64,0),
    SUMMIT("Summit", 210, 4, .32, 74,81,0,74,81,86,0,0),
    SIGNAL("Bright signal", 145, 2, .26, 81,86,81,86,0,0,0,0),
    BLOOM("Bloom", 240, 8, .14, 67,71,74,79,78,74,0,0);

    static final int RATE = 16000;
    static final int LIMIT = (int) (RepeatCalls.SHORT_MS * RATE / 1000);
    final String label;
    private final int step;
    private final double decay, harmonic;
    private final int[] notes;

    Tones(String label, int ms, double decay, double harmonic, int... notes) {
        this.label = label;
        this.step = ms * RATE / 1000;
        this.decay = decay;
        this.harmonic = harmonic;
        this.notes = notes;
    }

    short[] render() {
        short[] frames = new short[notes.length * step];
        for (int n = 0; n < notes.length; n++) {
            if (notes[n] == 0) continue;
            double frequency = 440 * Math.pow(2, (notes[n] - 69) / 12.0);
            for (int i = 0; i < step; i++) {
                double time = i / (double) RATE;
                double phase = 2 * Math.PI * frequency * time;
                double envelope = Math.min(1, time * 90) * Math.min(1, (step - 1 - i) / 400.0)
                        * Math.exp(-decay * time);
                double wave = Math.sin(phase) + harmonic * Math.sin(phase * 2.01);
                frames[n * step + i] = (short) (18000 * envelope * wave / (1 + harmonic));
            }
        }
        return frames;
    }
}
