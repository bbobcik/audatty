package cz.auderis.audatty.terminal.core;

/**
 * Character sets that can be designated into G0-G3 with {@code ESC ( F} and
 * related sequences.
 */
public enum TerminalCharset {

    /**
     * US ASCII, designated by final byte {@code B}; also used for unsupported
     * national replacement sets.
     */
    ASCII,

    /**
     * DEC Special Graphics, designated by final byte {@code 0}, which maps
     * {@code 0x5F-0x7E} to line-drawing and symbol glyphs.
     */
    DEC_SPECIAL_GRAPHICS;

    private static final String DEC_GRAPHICS = " ◆▒␉␌␍␊°±␤␋┘┐┌└┼"
            + "⎺⎻─⎼⎽├┤┴┬│≤≥π≠£·";

    /**
     * Returns the charset designated by an SCS final byte.
     */
    public static TerminalCharset fromDesignator(int finalByte) {
        return finalByte == '0' ? DEC_SPECIAL_GRAPHICS : ASCII;
    }

    /**
     * Translates a printable code point through this charset.
     */
    public int translate(int codePoint) {
        if (this == DEC_SPECIAL_GRAPHICS && codePoint >= 0x5F && codePoint <= 0x7E) {
            return DEC_GRAPHICS.charAt(codePoint - 0x5F);
        }
        return codePoint;
    }
}
