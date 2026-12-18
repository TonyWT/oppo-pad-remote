package dev.codex.padremote;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TranscriptFormatterTest {
    @Test public void removesOnlyTheFinalSentencePeriod() {
        assertEquals("第一句。第二句", TranscriptFormatter.format("<|zh|>第一句。第二句。"));
        assertEquals("Version 1.2", TranscriptFormatter.format("Version 1.2."));
    }

    @Test public void preservesOtherPunctuation() {
        assertEquals("你好，世界？", TranscriptFormatter.format("你好，世界？"));
        assertEquals("等一下……", TranscriptFormatter.format("等一下……"));
        assertEquals("Wait...", TranscriptFormatter.format("Wait..."));
    }
}
