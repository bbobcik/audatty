package cz.auderis.audatty.terminal.core;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Mutable terminal-screen model shared by the parser, Swing renderer, tests,
 * and higher-level observers.
 * <p>
 * The screen owns the visible cell buffer, scrollback, cursor, current text
 * style, scroll margins, and terminal modes that affect both output rendering
 * and future input encoding.
 * {@link TerminalParser} calls methods on this class when it decodes terminal
 * output.
 * Swing code reads the same state to paint cells, report size, encode
 * application cursor/keypad modes, and decide whether paste should use bracketed
 * wrappers.
 * <p>
 * Coordinates are zero-based columns and rows.
 * Public mutators clamp cursor-affecting coordinates where terminal protocols
 * normally do so, while direct cell access validates bounds.
 * The class is not synchronized; callers are expected to use it from the same
 * terminal/session flow that feeds output into the parser and schedules UI
 * repainting.
 */

@Slf4j
public final class TerminalScreen {

    private final int scrollbackLimit;
    private final List<List<TerminalCell>> scrollback;
    private TerminalSize size;
    private TerminalBuffer buffer;
    private TerminalCursor cursor;
    private TerminalTextStyle currentStyle;
    private TerminalBuffer mainBuffer;
    private TerminalCursor mainCursor;
    private TerminalTextStyle mainStyle;
    private boolean mainPendingWrap;
    private TerminalCursor savedCursor;
    private boolean alternateScreen;
    private boolean bracketedPaste;
    private boolean applicationCursorKeys;
    private boolean applicationKeypad;
    private TerminalMouseTrackingMode mouseTrackingMode;
    private boolean sgrMouseMode;
    private boolean focusReporting;
    private boolean synchronizedOutput;
    private boolean alternateScrollMode;
    private long scrolledLineCount;
    private TerminalCursorShape cursorShape;
    private boolean pendingWrap;
    private int scrollTop;
    private int scrollBottom;

    /**
     * Creates a screen with a fixed initial size and bounded scrollback.
     *
     * @param size initial visible terminal size
     * @param scrollbackLimit maximum number of lines retained when the main
     *                        screen scrolls, or zero to disable scrollback
     */
    public TerminalScreen(TerminalSize size, int scrollbackLimit) {
        if (scrollbackLimit < 0) {
            throw new IllegalArgumentException("Scrollback limit must not be negative");
        }
        this.size = size;
        this.buffer = new TerminalBuffer(size);
        this.cursor = TerminalCursor.home();
        this.savedCursor = TerminalCursor.home();
        this.currentStyle = TerminalTextStyle.defaults();
        this.mouseTrackingMode = TerminalMouseTrackingMode.NONE;
        this.alternateScrollMode = true;
        this.cursorShape = TerminalCursorShape.DEFAULT;
        this.scrollbackLimit = scrollbackLimit;
        this.scrollback = new ArrayList<>();
        this.scrollTop = 0;
        this.scrollBottom = size.rows() - 1;
        log.debug("Terminal screen created columns={} rows={} scrollbackLimit={}",
                size.columns(),
                size.rows(),
                scrollbackLimit);
    }

    /**
     * Handles the size operation.
     */
    public TerminalSize size() {
        return size;
    }

    /**
     * Handles the cursor operation.
     */
    public TerminalCursor cursor() {
        return cursor;
    }

    /**
     * Handles the current style operation.
     */
    public TerminalTextStyle currentStyle() {
        return currentStyle;
    }

    /**
     * Updates the set current style value.
     */
    public void setCurrentStyle(TerminalTextStyle currentStyle) {
        if (currentStyle == null) {
            throw new IllegalArgumentException("Current style must be specified");
        }
        this.currentStyle = currentStyle;
    }

    /**
     * Handles the cell at operation.
     */
    public TerminalCell cellAt(int column, int row) {
        return buffer.cellAt(column, row);
    }

    /**
     * Handles the scrollback operation.
     */
    public List<List<TerminalCell>> scrollback() {
        return scrollback.stream()
                         .map(List::copyOf)
                         .toList();
    }

    /**
     * Returns the number of lines currently retained in scrollback.
     */
    public int scrollbackSize() {
        return scrollback.size();
    }

    /**
     * Returns the total number of lines that have ever been appended to
     * scrollback, including lines later discarded by the scrollback limit.
     * <p>
     * Together with {@link #lineCellAt(int, long)} this defines stable absolute
     * line numbers: retained scrollback occupies
     * {@code [scrolledLineCount() - scrollbackSize(), scrolledLineCount())} and
     * visible row {@code r} is line {@code scrolledLineCount() + r}.
     */
    public long scrolledLineCount() {
        return scrolledLineCount;
    }

    /**
     * Returns the cell at an absolute line number.
     * Lines that were discarded from scrollback, lie below the visible screen, or
     * columns beyond a shorter historic line resolve to a default blank cell.
     */
    public TerminalCell lineCellAt(int column, long line) {
        final long firstRetained = scrolledLineCount - scrollback.size();
        if (column < 0 || line < firstRetained) {
            return TerminalCell.blank(TerminalTextStyle.defaults());
        }
        if (line < scrolledLineCount) {
            final List<TerminalCell> historic = scrollback.get((int) (line - firstRetained));
            return column < historic.size() ? historic.get(column) : TerminalCell.blank(TerminalTextStyle.defaults());
        }
        final long row = line - scrolledLineCount;
        if (row >= size.rows() || column >= size.columns()) {
            return TerminalCell.blank(TerminalTextStyle.defaults());
        }
        return buffer.cellAt(column, (int) row);
    }

    /**
     * Returns the cell shown at a viewport row when the view is scrolled
     * {@code scrollOffset} lines back into scrollback.
     */
    public TerminalCell viewCellAt(int column, int viewRow, int scrollOffset) {
        return lineCellAt(column, scrolledLineCount - scrollOffset + viewRow);
    }

    /**
     * Returns the text of an absolute line between two inclusive columns.
     */
    public String absoluteLineText(long line, int fromColumn, int toColumn) {
        final long firstRetained = scrolledLineCount - scrollback.size();
        final int lineColumns = line >= firstRetained && line < scrolledLineCount
                ? scrollback.get((int) (line - firstRetained))
                            .size()
                : size.columns();
        final int from = Math.max(0, fromColumn);
        final int to = Math.min(lineColumns - 1, toColumn);
        if (from > to) {
            return "";
        }
        StringBuilder result = new StringBuilder(to - from + 1);
        for (int column = from; column <= to; column++) {
            TerminalCell cell = lineCellAt(column, line);
            if (cell.width() > 0) {
                result.append(cell.text());
            }
        }
        return result.toString();
    }

    /**
     * Indicates whether mouse-wheel input in the alternate screen should be sent
     * as cursor-key presses when mouse tracking is off (DEC private mode 1007).
     */
    public boolean alternateScrollMode() {
        return alternateScrollMode;
    }

    /**
     * Enables or disables alternate scroll mode (DEC private mode 1007).
     */
    public void setAlternateScrollMode(boolean enabled) {
        if (alternateScrollMode != enabled) {
            log.debug("Terminal alternate scroll mode changed enabled={}", enabled);
        }
        alternateScrollMode = enabled;
    }

    /**
     * Returns whether alternate screen is true for the current state.
     */
    public boolean alternateScreen() {
        return alternateScreen;
    }

    /**
     * Returns whether bracketed paste is true for the current state.
     */
    public boolean bracketedPaste() {
        return bracketedPaste;
    }

    /**
     * Returns whether application cursor keys is true for the current state.
     */
    public boolean applicationCursorKeys() {
        return applicationCursorKeys;
    }

    /**
     * Indicates whether the remote application requested application keypad mode.
     *
     * @return {@code true} when keypad keys should emit application-keypad sequences
     */
    public boolean applicationKeypad() {
        return applicationKeypad;
    }

    /**
     * Returns the mouse tracking mode requested by the remote application.
     *
     * @return active mouse tracking mode, or {@link TerminalMouseTrackingMode#NONE}
     */
    public TerminalMouseTrackingMode mouseTrackingMode() {
        return mouseTrackingMode;
    }

    /**
     * Indicates whether mouse events should use xterm SGR coordinate encoding.
     *
     * @return {@code true} when private mode 1006 is enabled
     */
    public boolean sgrMouseMode() {
        return sgrMouseMode;
    }

    /**
     * Returns whether focus reporting is true for the current state.
     */
    public boolean focusReporting() {
        return focusReporting;
    }

    /**
     * Handles the cursor shape operation.
     */
    public TerminalCursorShape cursorShape() {
        return cursorShape;
    }

    /**
     * Returns whether synchronized output is true for the current state.
     */
    public boolean synchronizedOutput() {
        return synchronizedOutput;
    }

    /**
     * Writes one printable BMP character at the cursor using terminal wrapping
     * and width rules.
     *
     * @param character non-control character to place on the screen
     */
    public void put(char character) {
        if (Character.isISOControl(character)) {
            throw new IllegalArgumentException("Printable character expected");
        }
        putCodePoint(character);
    }

    /**
     * Writes one decoded Unicode code point using terminal cell-width rules.
     *
     * @param codePoint printable Unicode code point
     */
    public void putCodePoint(int codePoint) {
        if (Character.isISOControl(codePoint)) {
            throw new IllegalArgumentException("Printable character expected");
        }
        int width = TerminalUnicodeWidth.cellWidth(codePoint);
        if (width == 0) {
            appendCombiningCodePoint(codePoint);
            return;
        }
        applyPendingWrap();
        if (width == 2 && cursor.column() == size.columns() - 1) {
            // A double-width glyph cannot start in the final column, so terminals
            // leave that cell blank and wrap before writing the glyph.
            buffer.put(cursor.column(), cursor.row(), TerminalCell.blank(currentStyle));
            pendingWrap = true;
            applyPendingWrap();
        }
        clearCellForWrite(cursor.column(), cursor.row());
        buffer.put(cursor.column(), cursor.row(), new TerminalCell(new String(Character.toChars(codePoint)), width, currentStyle));
        if (width == 2 && cursor.column() + 1 < size.columns()) {
            buffer.put(cursor.column() + 1, cursor.row(), TerminalCell.continuation(currentStyle));
        }
        if (cursor.column() + width >= size.columns()) {
            pendingWrap = true;
        } else {
            cursor = new TerminalCursor(cursor.column() + width, cursor.row(), cursor.visible());
        }
    }

    /**
     * Appends a zero-width combining code point to the previous printable cell.
     * <p>
     * If no previous base cell exists, the mark is written as a visible-width
     * cell so the screen remains inspectable instead of silently losing input.
     */
    private void appendCombiningCodePoint(int codePoint) {
        int column = pendingWrap ? size.columns() - 1 : cursor.column() - 1;
        int row = cursor.row();
        if (column < 0) {
            buffer.put(cursor.column(), cursor.row(), new TerminalCell(new String(Character.toChars(codePoint)), 1, currentStyle));
            if (cursor.column() == size.columns() - 1) {
                pendingWrap = true;
            } else {
                cursor = new TerminalCursor(cursor.column() + 1, cursor.row(), cursor.visible());
            }
            return;
        }
        TerminalCell cell = buffer.cellAt(column, row);
        if (cell.width() == 0 && column > 0) {
            column--;
            cell = buffer.cellAt(column, row);
        }
        if (cell.width() == 0) {
            return;
        }
        buffer.put(column, row, cell.appendCodePoint(codePoint));
    }

    /**
     * Performs deferred automatic wrapping before the next printable cell is
     * written.
     * <p>
     * Terminals do not wrap immediately after writing the final column; they set
     * a pending-wrap flag and move to the next line only when another printable
     * character arrives.
     */
    private void applyPendingWrap() {
        if (pendingWrap) {
            cursor = new TerminalCursor(0, cursor.row(), cursor.visible());
            lineFeed();
            pendingWrap = false;
        }
    }

    /**
     * Clears neighboring continuation cells before overwriting a position.
     * This preserves the invariant that double-width cells have a single
     * leading cell followed by one continuation cell and no stale halves.
     */
    private void clearCellForWrite(int column, int row) {
        TerminalCell cell = buffer.cellAt(column, row);
        if (cell.width() == 0 && column > 0) {
            buffer.put(column - 1, row, TerminalCell.blank(currentStyle));
        }
        if (column > 0 && buffer.cellAt(column - 1, row)
                                .width() == 2) {
            buffer.put(column - 1, row, TerminalCell.blank(currentStyle));
        }
        if (cell.width() == 2 && column + 1 < size.columns()) {
            buffer.put(column + 1, row, TerminalCell.blank(currentStyle));
        }
    }

    /**
     * Moves the cursor down one row, scrolling inside the active margins when
     * the cursor is already on the bottom margin.
     */
    public void lineFeed() {
        if (cursor.row() == scrollBottom) {
            scrollUpWithinMargins();
        } else {
            cursor = new TerminalCursor(cursor.column(), cursor.row() + 1, cursor.visible());
        }
        pendingWrap = false;
    }

    /**
     * Coordinates the scroll up within margins helper behavior for the surrounding workflow.
     */
    private void scrollUpWithinMargins() {
        if (!alternateScreen && scrollTop == 0 && scrollBottom == size.rows() - 1) {
            addScrollbackLine(rowCells(0));
        }
        TerminalBuffer scrolled = new TerminalBuffer(size, currentStyle);
        for (int row = 0; row < size.rows(); row++) {
            copyRow(buffer, scrolled, row, row);
        }
        for (int row = scrollTop + 1; row <= scrollBottom; row++) {
            copyRow(buffer, scrolled, row, row - 1);
        }
        clearRow(scrolled, scrollBottom);
        buffer = scrolled;
    }

    /**
     * Coordinates the add scrollback line helper behavior for the surrounding workflow.
     */
    private void addScrollbackLine(List<TerminalCell> line) {
        if (scrollbackLimit == 0) {
            return;
        }
        scrollback.add(line);
        scrolledLineCount++;
        while (scrollback.size() > scrollbackLimit) {
            scrollback.removeFirst();
        }
    }

    /**
     * Coordinates the row cells helper behavior for the surrounding workflow.
     */
    private List<TerminalCell> rowCells(int row) {
        validateRow(row);
        List<TerminalCell> cells = new ArrayList<>(size.columns());
        for (int column = 0; column < size.columns(); column++) {
            cells.add(buffer.cellAt(column, row));
        }
        return Collections.unmodifiableList(cells);
    }

    private void copyRow(TerminalBuffer source, TerminalBuffer target, int sourceRow, int targetRow) {
        for (int column = 0; column < size.columns(); column++) {
            target.put(column, targetRow, source.cellAt(column, sourceRow));
        }
    }

    private void clearRow(TerminalBuffer target, int row) {
        for (int column = 0; column < size.columns(); column++) {
            target.put(column, row, TerminalCell.blank(currentStyle));
        }
    }

    private void validateRow(int row) {
        if (row < 0 || row >= size.rows()) {
            throw new IndexOutOfBoundsException("Row outside terminal screen: " + row);
        }
    }

    /**
     * Handles the carriage return operation.
     */
    public void carriageReturn() {
        cursor = new TerminalCursor(0, cursor.row(), cursor.visible());
        pendingWrap = false;
    }

    /**
     * Handles the reverse index operation.
     */
    public void reverseIndex() {
        if (cursor.row() == scrollTop) {
            scrollDownWithinMargins();
        } else {
            cursor = new TerminalCursor(cursor.column(), cursor.row() - 1, cursor.visible());
        }
        pendingWrap = false;
    }

    /**
     * Coordinates the scroll down within margins helper behavior for the surrounding workflow.
     */
    private void scrollDownWithinMargins() {
        TerminalBuffer scrolled = new TerminalBuffer(size, currentStyle);
        for (int row = 0; row < size.rows(); row++) {
            copyRow(buffer, scrolled, row, row);
        }
        for (int row = scrollBottom - 1; row >= scrollTop; row--) {
            copyRow(buffer, scrolled, row, row + 1);
        }
        clearRow(scrolled, scrollTop);
        buffer = scrolled;
    }

    /**
     * Handles the backspace operation.
     */
    public void backspace() {
        if (cursor.column() > 0) {
            cursor = new TerminalCursor(cursor.column() - 1, cursor.row(), cursor.visible());
        }
        pendingWrap = false;
    }

    /**
     * Handles the tab operation.
     */
    public void tab() {
        final int nextTabColumn = nextTabStop(cursor.column());
        final int lastColumn = size.columns() - 1;
        final int targetColumn = Math.min(nextTabColumn, lastColumn);
        moveCursorTo(targetColumn, cursor.row());
    }

    /**
     * Handles the move cursor to operation.
     */
    public void moveCursorTo(int column, int row) {
        int clampedColumn = Math.clamp(column, 0, size.columns() - 1);
        int clampedRow = Math.clamp(row, 0, size.rows() - 1);
        cursor = new TerminalCursor(clampedColumn, clampedRow, cursor.visible());
        pendingWrap = false;
    }

    private int nextTabStop(int column) {
        return ((column / 8) + 1) * 8;
    }

    /**
     * Handles the move cursor by operation.
     */
    public void moveCursorBy(int columnDelta, int rowDelta) {
        moveCursorTo(cursor.column() + columnDelta, cursor.row() + rowDelta);
    }

    /**
     * Updates the set cursor visible value.
     */
    public void setCursorVisible(boolean visible) {
        cursor = new TerminalCursor(cursor.column(), cursor.row(), visible);
    }

    /**
     * Handles the save cursor operation.
     */
    public void saveCursor() {
        savedCursor = cursor;
    }

    /**
     * Handles the restore cursor operation.
     */
    public void restoreCursor() {
        if (savedCursor == null) {
            return;
        }
        moveCursorTo(savedCursor.column(), savedCursor.row());
        cursor = new TerminalCursor(cursor.column(), cursor.row(), savedCursor.visible());
    }

    /**
     * Handles the clear line from cursor operation.
     */
    public void clearLineFromCursor() {
        eraseLine(0);
    }

    /**
     * Handles the erase line operation.
     */
    public void eraseLine(int mode) {
        switch (mode) {
            case 0 -> {
                for (int column = cursor.column(); column < size.columns(); column++) {
                    blankCell(column, cursor.row());
                }
            }
            case 1 -> {
                for (int column = 0; column <= cursor.column(); column++) {
                    blankCell(column, cursor.row());
                }
            }
            case 2 -> {
                for (int column = 0; column < size.columns(); column++) {
                    blankCell(column, cursor.row());
                }
            }
            default -> {
            }
        }
    }

    private void blankCell(int column, int row) {
        clearCellForWrite(column, row);
        buffer.put(column, row, TerminalCell.blank(currentStyle));
    }

    /**
     * Handles the erase characters operation.
     */
    public void eraseCharacters(int count) {
        final int positiveCount = Math.max(0, count);
        int endColumn = Math.min(size.columns(), cursor.column() + positiveCount);
        for (int column = cursor.column(); column < endColumn; column++) {
            blankCell(column, cursor.row());
        }
        pendingWrap = false;
    }

    /**
     * Handles the insert characters operation.
     */
    public void insertCharacters(int count) {
        int cells = Math.clamp(count, 0, size.columns() - cursor.column());
        if (cells == 0) {
            return;
        }
        for (int column = size.columns() - 1; column >= cursor.column() + cells; column--) {
            buffer.put(column, cursor.row(), buffer.cellAt(column - cells, cursor.row()));
        }
        for (int column = cursor.column(); column < cursor.column() + cells; column++) {
            blankCell(column, cursor.row());
        }
        pendingWrap = false;
    }

    /**
     * Handles the delete characters operation.
     */
    public void deleteCharacters(int count) {
        int cells = Math.clamp(count, 0, size.columns() - cursor.column());
        if (cells == 0) {
            return;
        }
        for (int column = cursor.column(); column < size.columns() - cells; column++) {
            buffer.put(column, cursor.row(), buffer.cellAt(column + cells, cursor.row()));
        }
        for (int column = size.columns() - cells; column < size.columns(); column++) {
            blankCell(column, cursor.row());
        }
        pendingWrap = false;
    }

    /**
     * Inserts blank lines at the cursor row within the active scroll region.
     * Rows below the cursor are shifted downward and rows outside the scroll
     * region are left unchanged.
     */
    public void insertLines(int count) {
        if (cursor.row() < scrollTop || cursor.row() > scrollBottom) {
            return;
        }
        int lines = Math.clamp(count, 0, scrollBottom - cursor.row() + 1);
        if (lines == 0) {
            return;
        }
        TerminalBuffer shifted = new TerminalBuffer(size, currentStyle);
        for (int row = 0; row < size.rows(); row++) {
            copyRow(buffer, shifted, row, row);
        }
        for (int row = cursor.row(); row <= scrollBottom - lines; row++) {
            copyRow(buffer, shifted, row, row + lines);
        }
        for (int row = cursor.row(); row < cursor.row() + lines; row++) {
            clearRow(shifted, row);
        }
        buffer = shifted;
        pendingWrap = false;
    }

    /**
     * Deletes lines at the cursor row within the active scroll region.
     * Rows below the deleted span shift upward and the bottom of the region is
     * cleared with cells using the current style.
     */
    public void deleteLines(int count) {
        if (cursor.row() < scrollTop || cursor.row() > scrollBottom) {
            return;
        }
        int lines = Math.clamp(count, 0, scrollBottom - cursor.row() + 1);
        if (lines == 0) {
            return;
        }
        TerminalBuffer shifted = new TerminalBuffer(size, currentStyle);
        for (int row = 0; row < size.rows(); row++) {
            copyRow(buffer, shifted, row, row);
        }
        for (int row = cursor.row() + lines; row <= scrollBottom; row++) {
            copyRow(buffer, shifted, row, row - lines);
        }
        for (int row = scrollBottom - lines + 1; row <= scrollBottom; row++) {
            clearRow(shifted, row);
        }
        buffer = shifted;
        pendingWrap = false;
    }

    /**
     * Handles the scroll up operation.
     */
    public void scrollUp(int count) {
        int lines = Math.clamp(count, 0, size.rows());
        for (int i = 0; i < lines; i++) {
            scrollUpWithinMargins();
        }
        pendingWrap = false;
    }

    /**
     * Handles the scroll down operation.
     */
    public void scrollDown(int count) {
        int lines = Math.clamp(count, 0, size.rows());
        for (int i = 0; i < lines; i++) {
            scrollDownWithinMargins();
        }
        pendingWrap = false;
    }

    /**
     * Sets the active top and bottom scroll margins.
     * Invalid or collapsed margins reset the region to the full screen, matching
     * the forgiving behavior expected from terminal control sequences.
     */
    public void setScrollRegion(int topRow, int bottomRow) {
        int top = Math.clamp(topRow, 0, size.rows() - 1);
        int bottom = Math.clamp(bottomRow, 0, size.rows() - 1);
        if (top >= bottom) {
            resetScrollRegion();
            return;
        }
        scrollTop = top;
        scrollBottom = bottom;
        moveCursorTo(0, 0);
    }

    /**
     * Resets reset scroll region state to its baseline behavior.
     */
    public void resetScrollRegion() {
        scrollTop = 0;
        scrollBottom = size.rows() - 1;
        moveCursorTo(0, 0);
    }

    /**
     * Handles the erase display operation.
     */
    public void eraseDisplay(int mode) {
        switch (mode) {
            case 0 -> {
                eraseLine(0);
                for (int row = cursor.row() + 1; row < size.rows(); row++) {
                    clearRow(row);
                }
            }
            case 1 -> {
                for (int row = 0; row < cursor.row(); row++) {
                    clearRow(row);
                }
                eraseLine(1);
            }
            case 2 -> {
                for (int row = 0; row < size.rows(); row++) {
                    clearRow(row);
                }
            }
            default -> {
            }
        }
    }

    private void clearRow(int row) {
        clearRow(buffer, row);
    }

    /**
     * Handles the clear screen operation.
     */
    public void clearScreen() {
        buffer = new TerminalBuffer(size, currentStyle);
        cursor = TerminalCursor.home();
        pendingWrap = false;
    }

    /**
     * Enters or leaves the alternate screen buffer.
     * <p>
     * Entering preserves the main buffer, cursor, style, and pending-wrap state,
     * then presents a fresh buffer.
     * Leaving restores the saved main state and discards the alternate buffer.
     */
    public void setAlternateScreen(boolean enabled) {
        if (enabled == alternateScreen) {
            return;
        }
        log.info("Terminal alternate screen changed enabled={}", enabled);
        if (enabled) {
            mainBuffer = buffer;
            mainCursor = cursor;
            mainStyle = currentStyle;
            mainPendingWrap = pendingWrap;
            buffer = new TerminalBuffer(size, currentStyle);
            cursor = TerminalCursor.home();
            pendingWrap = false;
            alternateScreen = true;
        } else {
            buffer = mainBuffer == null ? new TerminalBuffer(size, currentStyle) : mainBuffer;
            cursor = mainCursor == null ? TerminalCursor.home() : mainCursor;
            currentStyle = mainStyle == null ? TerminalTextStyle.defaults() : mainStyle;
            pendingWrap = mainPendingWrap;
            mainBuffer = null;
            mainCursor = null;
            mainStyle = null;
            mainPendingWrap = false;
            alternateScreen = false;
        }
    }

    /**
     * Updates the set bracketed paste value.
     */
    public void setBracketedPaste(boolean enabled) {
        if (bracketedPaste != enabled) {
            log.info("Terminal bracketed paste changed enabled={}", enabled);
        }
        bracketedPaste = enabled;
    }

    /**
     * Updates the set application cursor keys value.
     */
    public void setApplicationCursorKeys(boolean enabled) {
        if (applicationCursorKeys != enabled) {
            log.debug("Terminal application cursor keys changed enabled={}", enabled);
        }
        applicationCursorKeys = enabled;
    }

    /**
     * Enables or disables application keypad mode.
     *
     * @param enabled {@code true} to emit application-keypad sequences
     */
    public void setApplicationKeypad(boolean enabled) {
        if (applicationKeypad != enabled) {
            log.debug("Terminal application keypad changed enabled={}", enabled);
        }
        applicationKeypad = enabled;
    }

    /**
     * Updates the mouse tracking mode requested by terminal private modes.
     *
     * @param mouseTrackingMode new mouse tracking mode
     */
    public void setMouseTrackingMode(TerminalMouseTrackingMode mouseTrackingMode) {
        TerminalMouseTrackingMode updatedMode = mouseTrackingMode == null ? TerminalMouseTrackingMode.NONE : mouseTrackingMode;
        if (this.mouseTrackingMode != updatedMode) {
            log.info("Terminal mouse tracking mode changed mode={}", updatedMode);
        }
        this.mouseTrackingMode = updatedMode;
    }

    /**
     * Enables or disables xterm SGR mouse encoding.
     *
     * @param enabled {@code true} to encode mouse events as SGR mouse reports
     */
    public void setSgrMouseMode(boolean enabled) {
        if (sgrMouseMode != enabled) {
            log.debug("Terminal SGR mouse mode changed enabled={}", enabled);
        }
        sgrMouseMode = enabled;
    }

    /**
     * Updates the set focus reporting value.
     */
    public void setFocusReporting(boolean enabled) {
        if (focusReporting != enabled) {
            log.debug("Terminal focus reporting changed enabled={}", enabled);
        }
        focusReporting = enabled;
    }

    /**
     * Updates the set cursor shape value.
     */
    public void setCursorShape(TerminalCursorShape cursorShape) {
        TerminalCursorShape updatedShape = cursorShape == null ? TerminalCursorShape.DEFAULT : cursorShape;
        if (this.cursorShape != updatedShape) {
            log.debug("Terminal cursor shape changed shape={}", updatedShape);
        }
        this.cursorShape = updatedShape;
    }

    /**
     * Updates the set synchronized output value.
     */
    public void setSynchronizedOutput(boolean enabled) {
        if (synchronizedOutput != enabled) {
            log.info("Terminal synchronized output changed enabled={}", enabled);
        }
        synchronizedOutput = enabled;
    }

    /**
     * Resizes the visible screen and any saved main-buffer state.
     * Existing cells are copied from the upper-left rectangle that fits in the
     * new size, scroll margins reset to the full screen, cursors are clamped,
     * and deferred wrapping is cleared.
     */
    public void resize(TerminalSize newSize) {
        if (!size.equals(newSize)) {
            log.info("Terminal screen resized oldColumns={} oldRows={} newColumns={} newRows={}",
                    size.columns(),
                    size.rows(),
                    newSize.columns(),
                    newSize.rows());
        }
        if (alternateScreen && mainBuffer != null) {
            mainBuffer = resizeBuffer(mainBuffer, size, newSize, mainStyle == null ? currentStyle : mainStyle);
            if (mainCursor != null) {
                final int mainColumn = Math.min(mainCursor.column(), newSize.columns() - 1);
                final int mainRow = Math.min(mainCursor.row(), newSize.rows() - 1);
                mainCursor = new TerminalCursor(
                        mainColumn,
                        mainRow,
                        mainCursor.visible());
            }
        }
        TerminalBuffer resized = resizeBuffer(buffer, size, newSize, currentStyle);
        size = newSize;
        buffer = resized;
        scrollTop = 0;
        scrollBottom = newSize.rows() - 1;
        final int cursorColumn = Math.min(cursor.column(), newSize.columns() - 1);
        final int cursorRow = Math.min(cursor.row(), newSize.rows() - 1);
        cursor = new TerminalCursor(
                cursorColumn,
                cursorRow,
                cursor.visible());
        pendingWrap = false;
    }

    /**
     * Coordinates the resize buffer helper behavior for the surrounding workflow.
     */
    private TerminalBuffer resizeBuffer(TerminalBuffer source, TerminalSize oldSize, TerminalSize newSize, TerminalTextStyle style) {
        TerminalBuffer resized = new TerminalBuffer(newSize, style);
        int columnsToCopy = Math.min(oldSize.columns(), newSize.columns());
        int rowsToCopy = Math.min(oldSize.rows(), newSize.rows());
        for (int row = 0; row < rowsToCopy; row++) {
            for (int column = 0; column < columnsToCopy; column++) {
                resized.put(column, row, source.cellAt(column, row));
            }
        }
        return resized;
    }

    /**
     * Handles the line text operation.
     */
    public String lineText(int row) {
        validateRow(row);
        return lineText(row, 0, size.columns() - 1);
    }

    /**
     * Handles the line text operation.
     */
    public String lineText(int row, int fromColumn, int toColumn) {
        validateRow(row);
        int from = Math.clamp(fromColumn, 0, size.columns() - 1);
        int to = Math.clamp(toColumn, 0, size.columns() - 1);
        if (from > to) {
            return "";
        }
        StringBuilder result = new StringBuilder(size.columns());
        for (int column = from; column <= to; column++) {
            TerminalCell cell = buffer.cellAt(column, row);
            if (cell.width() > 0) {
                result.append(cell.text());
            }
        }
        return result.toString();
    }
}
