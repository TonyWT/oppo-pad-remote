package dev.codex.padremote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public final class XhsVideoProgressTest {
    @Test public void seeksRelativeToTheDisplayedTime() {
        XhsVideoProgress progress = XhsVideoProgress.parse("已播放到0分9秒，共2分10秒");
        assertEquals(19f / 130f, progress.fractionAfter(10), 0.00001f);
        assertEquals(0f, progress.fractionAfter(-10), 0.00001f);
    }

    @Test public void supportsHoursAndClampsToTheEnd() {
        XhsVideoProgress progress = XhsVideoProgress.parse("已播放到1小时2分钟, 共1小时2分5秒");
        assertEquals(1f, progress.fractionAfter(10), 0.00001f);
    }

    @Test public void rejectsUnusableTimestamps() {
        assertNull(XhsVideoProgress.parse("播放进度"));
        assertNull(XhsVideoProgress.parse("已播放到5秒，共0秒"));
        assertNull(XhsVideoProgress.parse("已播放到5秒，共3秒"));
    }
}
