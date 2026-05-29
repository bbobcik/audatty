package cz.auderis.audatty.terminal.core;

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

    public TerminalTextStyle withForeground(TerminalColor foreground) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    public TerminalTextStyle withBackground(TerminalColor background) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    public TerminalTextStyle withBold(boolean bold) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    public TerminalTextStyle withFaint(boolean faint) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    public TerminalTextStyle withItalic(boolean italic) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    public TerminalTextStyle withUnderline(boolean underline) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    public TerminalTextStyle withStrikethrough(boolean strikethrough) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }

    public TerminalTextStyle withInverse(boolean inverse) {
        return new TerminalTextStyle(foreground, background, bold, faint, italic, underline, strikethrough, inverse);
    }
}
