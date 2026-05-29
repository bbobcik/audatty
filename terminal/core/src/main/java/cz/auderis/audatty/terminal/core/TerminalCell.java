package cz.auderis.audatty.terminal.core;

import java.util.Objects;

/**
 * One terminal grid cell.
 * A printable glyph may occupy one or two cells.
 * The leading cell stores the rendered text and width, while a continuation
 * cell has width {@code 0} and empty text.
 */
public final class TerminalCell {

    private final String text;
    private final int width;
    private final TerminalTextStyle style;

    public TerminalCell(char character, TerminalTextStyle style) {
        this(String.valueOf(character), 1, style);
    }

    public TerminalCell(char character) {
        this(character, TerminalTextStyle.defaults());
    }

    public TerminalCell(String text, int width, TerminalTextStyle style) {
        if (text == null) {
            throw new IllegalArgumentException("Terminal cell text must be specified");
        }
        if (style == null) {
            throw new IllegalArgumentException("Terminal cell style must be specified");
        }
        if (width < 0 || width > 2) {
            throw new IllegalArgumentException("Terminal cell width must be between 0 and 2");
        }
        if (width == 0 && !text.isEmpty()) {
            throw new IllegalArgumentException("Terminal continuation cell must not contain text");
        }
        if (width > 0 && text.isEmpty()) {
            throw new IllegalArgumentException("Terminal printable cell must contain text");
        }
        if (width > 0 && text.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Terminal cell text must be printable");
        }
        this.text = text;
        this.width = width;
        this.style = style;
    }

    public static TerminalCell blank() {
        return blank(TerminalTextStyle.defaults());
    }

    public static TerminalCell blank(TerminalTextStyle style) {
        return new TerminalCell(" ", 1, style);
    }

    public static TerminalCell continuation(TerminalTextStyle style) {
        return new TerminalCell("", 0, style);
    }

    public TerminalCell appendCodePoint(int codePoint) {
        if (width == 0) {
            throw new IllegalStateException("Cannot append text to a continuation cell");
        }
        return new TerminalCell(text + new String(Character.toChars(codePoint)), width, style);
    }

    public String text() {
        return text;
    }

    public int width() {
        return width;
    }

    public TerminalTextStyle style() {
        return style;
    }

    public char character() {
        return text.isEmpty() ? ' ' : text.charAt(0);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof TerminalCell that)) {
            return false;
        }
        return width == that.width
                && text.equals(that.text)
                && style.equals(that.style);
    }

    @Override
    public int hashCode() {
        return Objects.hash(text, width, style);
    }

    @Override
    public String toString() {
        return "TerminalCell[text=" + text + ", width=" + width + ", style=" + style + ']';
    }

}
