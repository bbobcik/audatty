package cz.auderis.audatty.terminal.core;

/**
 * Carries terminal text style data across terminal core boundaries.
 */

public record TerminalTextStyle(
        TerminalColor foreground,
        TerminalColor background,
        boolean bold,
        boolean faint,
        boolean italic,
        boolean underline,
        boolean strikethrough,
        boolean inverse
) {

    public TerminalTextStyle {
        if (foreground == null) {
            throw new IllegalArgumentException("Foreground color must be specified");
        }
        if (background == null) {
            throw new IllegalArgumentException("Background color must be specified");
        }
    }

    /**
     * Handles the defaults operation.
     */
    public static TerminalTextStyle defaults() {
        return new TerminalTextStyle(
                TerminalColor.defaults(),
                TerminalColor.defaults(),
                false,
                false,
                false,
                false,
                false,
                false);
    }

    /**
     * Handles the with foreground operation.
     */
    public TerminalTextStyle withForeground(TerminalColor foreground) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    /**
     * Handles the with background operation.
     */
    public TerminalTextStyle withBackground(TerminalColor background) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    /**
     * Handles the with bold operation.
     */
    public TerminalTextStyle withBold(boolean bold) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    /**
     * Handles the with faint operation.
     */
    public TerminalTextStyle withFaint(boolean faint) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    /**
     * Handles the with italic operation.
     */
    public TerminalTextStyle withItalic(boolean italic) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    /**
     * Handles the with underline operation.
     */
    public TerminalTextStyle withUnderline(boolean underline) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    /**
     * Handles the with strikethrough operation.
     */
    public TerminalTextStyle withStrikethrough(boolean strikethrough) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    /**
     * Handles the with inverse operation.
     */
    public TerminalTextStyle withInverse(boolean inverse) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }
}
