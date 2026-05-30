package cz.auderis.audatty.terminal.core;

/**
 * Terminal cell-width policy for decoded Unicode code points.
 * Combining marks have width {@code 0}, common East Asian wide and emoji
 * ranges have width {@code 2}, and ambiguous-width characters remain narrow.
 */
public final class TerminalUnicodeWidth {

    private TerminalUnicodeWidth() {
    }

    /**
     * Handles the cell width operation.
     */
    public static int cellWidth(int codePoint) {
        if (isCombining(codePoint)) {
            return 0;
        }
        if (isWide(codePoint)) {
            return 2;
        }
        return 1;
    }

    /**
     * Returns whether is combining is true for the current state.
     */
    private static boolean isCombining(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || inRange(codePoint, 0x200D, 0x200D)
                || inRange(codePoint, 0xFE00, 0xFE0F);
    }

    /**
     * Returns whether is wide is true for the current state.
     */
    private static boolean isWide(int codePoint) {
        return inRange(codePoint, 0x1100, 0x115F)
                || inRange(codePoint, 0x231A, 0x231B)
                || inRange(codePoint, 0x2329, 0x232A)
                || inRange(codePoint, 0x23E9, 0x23EC)
                || inRange(codePoint, 0x23F0, 0x23F0)
                || inRange(codePoint, 0x23F3, 0x23F3)
                || inRange(codePoint, 0x25FD, 0x25FE)
                || inRange(codePoint, 0x2614, 0x2615)
                || inRange(codePoint, 0x2648, 0x2653)
                || inRange(codePoint, 0x267F, 0x267F)
                || inRange(codePoint, 0x2693, 0x2693)
                || inRange(codePoint, 0x26A1, 0x26A1)
                || inRange(codePoint, 0x26AA, 0x26AB)
                || inRange(codePoint, 0x26BD, 0x26BE)
                || inRange(codePoint, 0x26C4, 0x26C5)
                || inRange(codePoint, 0x26CE, 0x26CE)
                || inRange(codePoint, 0x26D4, 0x26D4)
                || inRange(codePoint, 0x26EA, 0x26EA)
                || inRange(codePoint, 0x26F2, 0x26F3)
                || inRange(codePoint, 0x26F5, 0x26F5)
                || inRange(codePoint, 0x26FA, 0x26FA)
                || inRange(codePoint, 0x26FD, 0x26FD)
                || inRange(codePoint, 0x2705, 0x2705)
                || inRange(codePoint, 0x270A, 0x270B)
                || inRange(codePoint, 0x2728, 0x2728)
                || inRange(codePoint, 0x274C, 0x274C)
                || inRange(codePoint, 0x274E, 0x274E)
                || inRange(codePoint, 0x2753, 0x2755)
                || inRange(codePoint, 0x2757, 0x2757)
                || inRange(codePoint, 0x2795, 0x2797)
                || inRange(codePoint, 0x27B0, 0x27B0)
                || inRange(codePoint, 0x27BF, 0x27BF)
                || inRange(codePoint, 0x2B1B, 0x2B1C)
                || inRange(codePoint, 0x2B50, 0x2B50)
                || inRange(codePoint, 0x2B55, 0x2B55)
                || inRange(codePoint, 0x2E80, 0xA4CF)
                || inRange(codePoint, 0xAC00, 0xD7A3)
                || inRange(codePoint, 0xF900, 0xFAFF)
                || inRange(codePoint, 0xFE10, 0xFE19)
                || inRange(codePoint, 0xFE30, 0xFE6F)
                || inRange(codePoint, 0xFF00, 0xFF60)
                || inRange(codePoint, 0xFFE0, 0xFFE6)
                || inRange(codePoint, 0x1F300, 0x1FAFF)
                || inRange(codePoint, 0x20000, 0x3FFFD);
    }

    private static boolean inRange(int codePoint, int first, int last) {
        return codePoint >= first && codePoint <= last;
    }

}
