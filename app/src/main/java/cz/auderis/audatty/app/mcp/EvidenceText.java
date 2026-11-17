package cz.auderis.audatty.app.mcp;

/** Applies the shared UTF-8 bound to reviewed evidence text. */
public final class EvidenceText {
    static final int MAX_BYTES = 8192;
    private EvidenceText() {}

    public static String bound(String text) {
        int length = Math.min(text.length(), MAX_BYTES);
        int bytes = 0;
        int end = 0;
        while (end < length) {
            int point = text.codePointAt(end);
            bytes += point <= 0x7f ? 1 : point <= 0x7ff ? 2 : point <= 0xffff ? 3 : 4;
            if (bytes > MAX_BYTES) break;
            end += Character.charCount(point);
        }
        return text.substring(0, end);
    }
}
