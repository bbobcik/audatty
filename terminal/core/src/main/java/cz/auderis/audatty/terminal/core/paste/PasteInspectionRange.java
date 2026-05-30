package cz.auderis.audatty.terminal.core.paste;

/**
 * Carries paste inspection range data across terminal paste inspection boundaries.
 */

public record PasteInspectionRange(int startInclusive, int endExclusive) {

    public PasteInspectionRange {
        if (startInclusive < 0) {
            throw new IllegalArgumentException("Range start must not be negative");
        }
        if (endExclusive < startInclusive) {
            throw new IllegalArgumentException("Range end must not be before start");
        }
    }

}
