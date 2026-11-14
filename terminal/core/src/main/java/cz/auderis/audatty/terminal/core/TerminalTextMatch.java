package cz.auderis.audatty.terminal.core;

/** A text match on one terminal line, with inclusive display columns. */
public record TerminalTextMatch(long line, int firstColumn, int lastColumn) {
}
