package dev.codex.padremote;

import java.util.Arrays;

/** Stateful IMA ADPCM decoder for ATVV 1.0 audio notifications. */
final class AtvvAudio {
    private static final int[] STEPS = {
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230,
        253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963,
        1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024,
        3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493,
        10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086,
        29794, 32767
    };
    private static final int[] OFFSETS = {-1, -1, -1, -1, 2, 4, 6, 8};

    final int rate;
    private final float[] samples;
    private int predictor;
    private int index;
    private int length;

    AtvvAudio(int rate) {
        this.rate = rate;
        samples = new float[rate * AtvvLink.MAX_SECONDS];
    }

    void synchronize(byte[] data) {
        if (data.length < 7) return;
        predictor = (short) (((data[4] & 255) << 8) | (data[5] & 255));
        index = Math.min(data[6] & 255, STEPS.length - 1);
    }

    void append(byte[] data) {
        for (byte value : data) {
            if (length >= samples.length) return;
            decode((value >>> 4) & 15);
            decode(value & 15);
        }
    }

    private void decode(int code) {
        int step = STEPS[index];
        int delta = step >> 3;
        if ((code & 1) != 0) delta += step >> 2;
        if ((code & 2) != 0) delta += step >> 1;
        if ((code & 4) != 0) delta += step;
        predictor += (code & 8) != 0 ? -delta : delta;
        predictor = Math.max(-32768, Math.min(32767, predictor));
        index = Math.max(0, Math.min(STEPS.length - 1, index + OFFSETS[code & 7]));
        samples[length++] = predictor / 32768f;
    }

    float[] finish() {
        return length < rate / 4 ? new float[0] : Arrays.copyOf(samples, length);
    }
}
