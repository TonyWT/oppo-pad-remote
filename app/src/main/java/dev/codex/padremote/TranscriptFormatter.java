package dev.codex.padremote;

/** Converts a recognizer result to text suitable for insertion into an editor. */
final class TranscriptFormatter {
    private TranscriptFormatter() {}

    static String format(String result) {
        String text = result.replaceAll("<\\|[^|]*\\|>", "").trim();
        if (text.endsWith("。") || (text.endsWith(".") && !text.endsWith(".."))) {
            return text.substring(0, text.length() - 1);
        }
        return text;
    }
}
