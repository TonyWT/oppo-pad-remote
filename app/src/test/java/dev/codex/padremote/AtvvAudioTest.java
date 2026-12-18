package dev.codex.padremote;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AtvvAudioTest {
    @Test public void ignoresSubQuarterSecondCapture() {
        AtvvAudio audio = new AtvvAudio(16_000);
        audio.append(new byte[1_999]);
        assertEquals(0, audio.finish().length);
    }

    @Test public void honorsPredictorAndHighNibbleFirst() {
        AtvvAudio audio = new AtvvAudio(16_000);
        audio.synchronize(new byte[] {10, 0, 0, 0, 0x12, 0x34, 0});
        byte[] frame = new byte[2_000];
        frame[0] = 0x70;
        frame[1] = (byte) 0x80;
        audio.append(frame);
        float[] samples = audio.finish();
        assertEquals(4_000, samples.length);
        assertEquals(4_671 / 32768f, samples[0], 0f);
        assertEquals(4_673 / 32768f, samples[1], 0f);
        assertEquals(4_672 / 32768f, samples[2], 0f);
    }
}
