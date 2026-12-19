package dev.codex.padremote;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses the playback clock exposed by the Xiaohongshu video detail screen. */
final class XhsVideoProgress {
    private static final Pattern CLOCK = Pattern.compile("^已播放到\\s*(.+?)[，,]\\s*共\\s*(.+)$");
    private static final Pattern TIME = Pattern.compile(
            "^(?:(\\d{1,4})小时)?(?:(\\d{1,4})分钟?)?(?:(\\d{1,4})秒)?$");

    private final int elapsedSeconds;
    private final int durationSeconds;

    private XhsVideoProgress(int elapsedSeconds, int durationSeconds) {
        this.elapsedSeconds = elapsedSeconds;
        this.durationSeconds = durationSeconds;
    }

    static XhsVideoProgress parse(CharSequence description) {
        if (description == null) return null;
        Matcher clock = CLOCK.matcher(description);
        if (!clock.matches()) return null;
        int elapsed = seconds(clock.group(1));
        int duration = seconds(clock.group(2));
        if (elapsed < 0 || duration <= 0 || elapsed > duration) return null;
        return new XhsVideoProgress(elapsed, duration);
    }

    float fractionAfter(int relativeSeconds) {
        int target = Math.max(0, Math.min(durationSeconds, elapsedSeconds + relativeSeconds));
        return target / (float) durationSeconds;
    }

    private static int seconds(String value) {
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return -1;
        Matcher time = TIME.matcher(trimmed);
        if (!time.matches()) return -1;
        return number(time.group(1)) * 3600 + number(time.group(2)) * 60 + number(time.group(3));
    }

    private static int number(String part) {
        return part == null ? 0 : Integer.parseInt(part);
    }
}
