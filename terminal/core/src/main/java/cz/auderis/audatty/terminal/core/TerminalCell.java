package cz.auderis.audatty.terminal.core;

import java.util.Objects;

/**
 * One terminal grid cell.
 *
 * A printable glyph may occupy one or two cells.
 * The leading cell stores the rendered text and width, while a continuation
 * cell has width {@code 0} and empty text.
 *
 * @param text printable cell text, a single space for blank cells, or empty
 *             text for continuation cells
 * @param width display width in terminal cells; {@code 0} marks a continuation
 *              cell, {@code 1} a normal cell, and {@code 2} a wide leading cell
 * @param style style applied when the cell is rendered
 */
public record TerminalCell(String text, int width, TerminalTextStyle style) {

    static final int MAX_TEXT_CODE_UNITS = 64;

    /**
     * Creates a one-cell printable cell using the default terminal style.
     *
     * @param character printable character to store
     */
    public TerminalCell(char character) {
        this(character, TerminalTextStyle.defaults());
    }

    /**
     * Creates a one-cell printable cell with an explicit style.
     *
     * @param character printable character to store
     * @param style style applied when rendered
     */
    public TerminalCell(char character, TerminalTextStyle style) {
        this(String.valueOf(character), 1, style);
    }

    /**
     * Validates the terminal-cell invariants used by screen mutation and
     * painting.
     */
    public TerminalCell {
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
        if (width > 0 && text.codePoints()
                             .anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Terminal cell text must be printable");
        }
    }

    /**
     * Creates a blank cell using the default style.
     *
     * @return styled blank cell
     */
    public static TerminalCell blank() {
        return blank(TerminalTextStyle.defaults());
    }

    /**
     * Creates a blank cell using the supplied style.
     *
     * @param style style for the blank cell
     * @return styled blank cell
     */
    public static TerminalCell blank(TerminalTextStyle style) {
        return new TerminalCell(" ", 1, style);
    }

    /**
     * Creates the trailing placeholder for a double-width glyph.
     *
     * @param style style associated with the wide glyph
     * @return continuation cell with width {@code 0}
     */
    public static TerminalCell continuation(TerminalTextStyle style) {
        return new TerminalCell("", 0, style);
    }

    /**
     * Returns a copy with an additional code point appended to the cell text.
     * This is used for combining marks that decorate an existing base glyph.
     *
     * @param codePoint Unicode code point to append
     * @return updated cell
     */
    public TerminalCell appendCodePoint(int codePoint) {
        if (width == 0) {
            throw new IllegalStateException("Cannot append text to a continuation cell");
        }
        if (text.length() + Character.charCount(codePoint) > MAX_TEXT_CODE_UNITS) {
            return this;
        }
        return new TerminalCell(text + new String(Character.toChars(codePoint)), width, style);
    }

    /**
     * Returns the text rendered for this cell.
     *
     * @return printable text or an empty string for continuation cells
     */
    @Override
    public String text() {
        return text;
    }

    /**
     * Returns the display width of this cell in terminal grid columns.
     *
     * @return {@code 0}, {@code 1}, or {@code 2}
     */
    @Override
    public int width() {
        return width;
    }

    /**
     * Returns the style attached to the cell.
     *
     * @return terminal text style
     */
    @Override
    public TerminalTextStyle style() {
        return style;
    }

    /**
     * Returns the first UTF-16 character for legacy tests and callers that only
     * handle single-character cells.
     *
     * @return first character, or a space for continuation cells
     */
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
    public String toString() {
        return "TerminalCell[text=" + text + ", width=" + width + ", style=" + style + ']';
    }

}
