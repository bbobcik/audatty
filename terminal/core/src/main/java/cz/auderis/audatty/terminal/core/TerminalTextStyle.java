package cz.auderis.audatty.terminal.core;

/**
 * Carries terminal text style data across terminal core boundaries.
 * <p>
 * {@code underline} is {@code true} for every underline style other than
 * {@link TerminalUnderlineStyle#NONE}; the two components are kept consistent by
 * the canonical constructor.
 */

public record TerminalTextStyle(
        TerminalColor foreground,
        TerminalColor background,
        boolean bold,
        boolean faint,
        boolean italic,
        boolean underline,
        boolean strikethrough,
        boolean inverse,
        boolean blink,
        boolean invisible,
        boolean overline,
        TerminalUnderlineStyle underlineStyle
) {

    public TerminalTextStyle {
        if (foreground == null) {
            throw new IllegalArgumentException("Foreground color must be specified");
        }
        if (background == null) {
            throw new IllegalArgumentException("Background color must be specified");
        }
        if (underlineStyle == null || (underline && underlineStyle == TerminalUnderlineStyle.NONE)) {
            underlineStyle = underline ? TerminalUnderlineStyle.SINGLE : TerminalUnderlineStyle.NONE;
        }
        underline = underlineStyle != TerminalUnderlineStyle.NONE;
    }

    /**
     * Creates a style with the attributes supported before blink, conceal,
     * overline, and underline styles were introduced.
     */
    public TerminalTextStyle(
            TerminalColor foreground,
            TerminalColor background,
            boolean bold,
            boolean faint,
            boolean italic,
            boolean underline,
            boolean strikethrough,
            boolean inverse
    ) {
        this(foreground, background, bold, faint, italic, underline, strikethrough, inverse, false, false, false, null);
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
     * Updates the with foreground value.
     */
    public TerminalTextStyle withForeground(TerminalColor foreground) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Updates the with background value.
     */
    public TerminalTextStyle withBackground(TerminalColor background) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Updates the with bold value.
     */
    public TerminalTextStyle withBold(boolean bold) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Updates the with faint value.
     */
    public TerminalTextStyle withFaint(boolean faint) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Updates the with italic value.
     */
    public TerminalTextStyle withItalic(boolean italic) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Sets or clears a single underline.
     */
    public TerminalTextStyle withUnderline(boolean underline) {
        return withUnderlineStyle(underline ? TerminalUnderlineStyle.SINGLE : TerminalUnderlineStyle.NONE);
    }

    /**
     * Sets the underline style; {@link TerminalUnderlineStyle#NONE} clears it.
     */
    public TerminalTextStyle withUnderlineStyle(TerminalUnderlineStyle underlineStyle) {
        final TerminalUnderlineStyle style = underlineStyle == null ? TerminalUnderlineStyle.NONE : underlineStyle;
        return new TerminalTextStyle(foreground, background, bold, faint, italic, style != TerminalUnderlineStyle.NONE, strikethrough, inverse, blink, invisible, overline, style);
    }

    /**
     * Updates the with strikethrough value.
     */
    public TerminalTextStyle withStrikethrough(boolean strikethrough) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Updates the with inverse value.
     */
    public TerminalTextStyle withInverse(boolean inverse) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Sets or clears blinking text (SGR 5/6 and 25).
     */
    public TerminalTextStyle withBlink(boolean blink) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Sets or clears concealed text (SGR 8 and 28).
     */
    public TerminalTextStyle withInvisible(boolean invisible) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }

    /**
     * Sets or clears overlined text (SGR 53 and 55).
     */
    public TerminalTextStyle withOverline(boolean overline) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse, blink, invisible, overline, underlineStyle);
    }
}
