package cz.auderis.audatty.terminal.core;

public record TerminalCell(char character, TerminalTextStyle style) {

    public TerminalCell {
        if (Character.isISOControl(character)) {
            throw new IllegalArgumentException("Terminal cell character must be printable");
        }
        if (style == null) {
            throw new IllegalArgumentException("Terminal cell style must be specified");
        }
    }

    public TerminalCell(char character) {
        this(character, TerminalTextStyle.defaults());
    }

    public static TerminalCell blank() {
        return blank(TerminalTextStyle.defaults());
    }

    public static TerminalCell blank(TerminalTextStyle style) {
        return new TerminalCell(' ', style);
    }
}
