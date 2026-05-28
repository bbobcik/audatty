package cz.auderis.audatty.terminal.core;

public record TerminalCell(char character) {

    public TerminalCell {
        if (Character.isISOControl(character)) {
            throw new IllegalArgumentException("Terminal cell character must be printable");
        }
    }

    public static TerminalCell blank() {
        return new TerminalCell(' ');
    }
}
