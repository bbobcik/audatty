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
    private final SavedCursorState[] savedCursorStates = new SavedCursorState[2];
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
    private boolean autoWrap;
    private boolean originMode;
    private boolean insertMode;
    private boolean[] tabStops;
    private final TerminalCharset[] charsets = new TerminalCharset[4];
    private int glCharset;
    private int lastPrintedCodePoint = -1;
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
        this.currentStyle = TerminalTextStyle.defaults();
        this.mouseTrackingMode = TerminalMouseTrackingMode.NONE;
        this.alternateScrollMode = true;
        this.autoWrap = true;
        this.tabStops = defaultTabStops(size.columns());
        resetCharsets();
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
    public void putCodePoint(int rawCodePoint) {
        if (Character.isISOControl(rawCodePoint)) {
            throw new IllegalArgumentException("Printable character expected");
        }
        final int codePoint = charsets[glCharset].translate(rawCodePoint);
        int width = TerminalUnicodeWidth.cellWidth(codePoint);
        if (width == 0) {
            appendCombiningCodePoint(codePoint);
            return;
        }
        lastPrintedCodePoint = codePoint;
        applyPendingWrap();
        if (!autoWrap && width == 2 && cursor.column() == size.columns() - 1) {
            width = 1;
        }
        if (insertMode) {
            shiftCellsRight(cursor.column(), cursor.row(), width);
        }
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
            pendingWrap = autoWrap;
        } else {
            cursor = new TerminalCursor(cursor.column() + width, cursor.row(), cursor.visible());
        }
    }

    private void shiftCellsRight(int fromColumn, int row, int cells) {
        for (int column = size.columns() - 1; column >= fromColumn + cells; column--) {
            buffer.put(column, row, buffer.cellAt(column - cells, row));
        }
    }

    /**
     * Repeats the most recently printed graphic character (REP, {@code CSI b}).
     * Does nothing when no character was printed since the last reset.
     */
    public void repeatLastCharacter(int count) {
        if (lastPrintedCodePoint < 0) {
            return;
        }
        final int repeated = lastPrintedCodePoint;
        final int limit = Math.clamp(count, 0, size.columns() * size.rows());
        final TerminalCharset active = charsets[glCharset];
        charsets[glCharset] = TerminalCharset.ASCII;
        try {
            for (int index = 0; index < limit; index++) {
                putCodePoint(repeated);
            }
        } finally {
            charsets[glCharset] = active;
        }
    }

    /**
     * Designates a character set into one of the G0-G3 slots.
     */
    public void designateCharset(int slot, TerminalCharset charset) {
        if (slot < 0 || slot >= charsets.length) {
            return;
        }
        charsets[slot] = charset == null ? TerminalCharset.ASCII : charset;
    }

    /**
     * Invokes G0-G3 into GL; SI selects G0 and SO selects G1.
     */
    public void invokeCharset(int slot) {
        if (slot >= 0 && slot < charsets.length) {
            glCharset = slot;
        }
    }

    /**
     * Returns the charset currently used for printable text.
     */
    public TerminalCharset activeCharset() {
        return charsets[glCharset];
    }

    private void resetCharsets() {
        java.util.Arrays.fill(charsets, TerminalCharset.ASCII);
        glCharset = 0;
    }

    /**
     * Returns whether automatic wrapping at the right margin is enabled (DECAWM).
     */
    public boolean autoWrap() {
        return autoWrap;
    }

    /**
     * Enables or disables automatic wrapping (DECAWM, private mode 7).
     */
    public void setAutoWrap(boolean enabled) {
        autoWrap = enabled;
        if (!enabled) {
            pendingWrap = false;
        }
    }

    /**
     * Returns whether cursor addressing is relative to the scroll region (DECOM).
     */
    public boolean originMode() {
        return originMode;
    }

    /**
     * Enables or disables origin mode (DECOM, private mode 6) and homes the
     * cursor.
     */
    public void setOriginMode(boolean enabled) {
        originMode = enabled;
        positionCursor(0, 0);
    }

    /**
     * Returns whether printing inserts cells instead of overwriting (IRM).
     */
    public boolean insertMode() {
        return insertMode;
    }

    /**
     * Enables or disables insert/replace mode (IRM, ANSI mode 4).
     */
    public void setInsertMode(boolean enabled) {
        insertMode = enabled;
    }

    /**
     * Moves the cursor to a CUP/HVP/VPA position, honoring origin mode.
     */
    public void positionCursor(int column, int row) {
        if (originMode) {
            moveCursorTo(column, Math.clamp((long) scrollTop + row, scrollTop, scrollBottom));
        } else {
            moveCursorTo(column, row);
        }
    }

    /**
     * Returns the zero-based cursor row as reported to the host, relative to
     * the top margin in origin mode.
     */
    public int reportedCursorRow() {
        return originMode ? Math.max(0, cursor.row() - scrollTop) : cursor.row();
    }

    /**
     * Sets a tab stop at the cursor column (HTS, {@code ESC H}).
     */
    public void setTabStop() {
        tabStops[cursor.column()] = true;
    }

    /**
     * Clears the tab stop at the cursor column (TBC 0) or all tab stops (TBC 3).
     */
    public void clearTabStops(int mode) {
        if (mode == 0) {
            tabStops[cursor.column()] = false;
        } else if (mode == 3) {
            java.util.Arrays.fill(tabStops, false);
        }
    }

    /**
     * Moves the cursor forward by {@code count} tab stops (CHT).
     */
    public void tabForward(int count) {
        for (int index = 0; index < Math.max(1, count); index++) {
            tab();
        }
    }

    /**
     * Moves the cursor backward by {@code count} tab stops (CBT).
     */
    public void tabBackward(int count) {
        int column = cursor.column();
        for (int index = 0; index < Math.max(1, count) && column > 0; index++) {
            column--;
            while (column > 0 && !tabStops[column]) {
                column--;
            }
        }
        moveCursorTo(column, cursor.row());
    }

    private static boolean[] defaultTabStops(int columns) {
        boolean[] stops = new boolean[columns];
        for (int column = 8; column < columns; column += 8) {
            stops[column] = true;
        }
        return stops;
    }

    /**
     * Fills the screen with {@code E} for screen alignment (DECALN, {@code ESC # 8}).
     */
    public void fillWithAlignmentPattern() {
        resetScrollRegion();
        for (int row = 0; row < size.rows(); row++) {
            for (int column = 0; column < size.columns(); column++) {
                buffer.put(column, row, new TerminalCell("E", 1, TerminalTextStyle.defaults()));
            }
        }
    }

    /**
     * Discards all retained scrollback lines ({@code CSI 3 J}).
     */
    public void clearScrollback() {
        scrollback.clear();
    }

    /**
     * Soft terminal reset (DECSTR, {@code CSI ! p}): resets modes, margins,
     * charsets, text style, and the saved cursor without clearing the screen.
     */
    public void softReset() {
        cursor = new TerminalCursor(cursor.column(), cursor.row(), true);
        insertMode = false;
        originMode = false;
        autoWrap = true;
        applicationKeypad = false;
        applicationCursorKeys = false;
        scrollTop = 0;
        scrollBottom = size.rows() - 1;
        resetCharsets();
        currentStyle = TerminalTextStyle.defaults();
        savedCursorStates[0] = null;
        savedCursorStates[1] = null;
        pendingWrap = false;
    }

    /**
     * Full terminal reset (RIS, {@code ESC c}): leaves the alternate screen,
     * clears the visible screen, and restores every mode to its initial value.
     * Scrollback is retained.
     */
    public void reset() {
        setAlternateScreen(false);
        softReset();
        bracketedPaste = false;
        mouseTrackingMode = TerminalMouseTrackingMode.NONE;
        sgrMouseMode = false;
        focusReporting = false;
        synchronizedOutput = false;
        alternateScrollMode = true;
        cursorShape = TerminalCursorShape.DEFAULT;
        tabStops = defaultTabStops(size.columns());
        lastPrintedCodePoint = -1;
        buffer = new TerminalBuffer(size, currentStyle);
        cursor = TerminalCursor.home();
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
        for (int candidate = column + 1; candidate < size.columns(); candidate++) {
            if (tabStops[candidate]) {
                return candidate;
            }
        }
        return size.columns() - 1;
    }

    /**
     * Handles the move cursor by operation.
     */
    public void moveCursorBy(int columnDelta, int rowDelta) {
        int row = cursor.row() + rowDelta;
        if (cursor.row() >= scrollTop && cursor.row() <= scrollBottom) {
            row = Math.clamp(row, scrollTop, scrollBottom);
        }
        moveCursorTo(cursor.column() + columnDelta, row);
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
        savedCursorStates[alternateScreen ? 1 : 0] = new SavedCursorState(
                cursor,
                currentStyle,
                pendingWrap,
                originMode,
                autoWrap,
                charsets.clone(),
                glCharset);
    }

    /**
     * Handles the restore cursor operation.
     */
    public void restoreCursor() {
        SavedCursorState saved = savedCursorStates[alternateScreen ? 1 : 0];
        if (saved == null) {
            originMode = false;
            currentStyle = TerminalTextStyle.defaults();
            resetCharsets();
            moveCursorTo(0, 0);
            return;
        }
        originMode = saved.originMode();
        autoWrap = saved.autoWrap();
        currentStyle = saved.style();
        System.arraycopy(saved.charsets(), 0, charsets, 0, charsets.length);
        glCharset = saved.glCharset();
        moveCursorTo(saved.cursor()
                          .column(), saved.cursor()
                                          .row());
        cursor = new TerminalCursor(cursor.column(), cursor.row(), saved.cursor()
                                                                         .visible());
        pendingWrap = saved.pendingWrap() && autoWrap && cursor.column() == size.columns() - 1;
    }

    /**
     * State captured by DECSC and restored by DECRC.
     */
    private record SavedCursorState(
            TerminalCursor cursor,
            TerminalTextStyle style,
            boolean pendingWrap,
            boolean originMode,
            boolean autoWrap,
            TerminalCharset[] charsets,
            int glCharset
    ) {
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
        positionCursor(0, 0);
    }

    /**
     * Resets reset scroll region state to its baseline behavior.
     */
    public void resetScrollRegion() {
        scrollTop = 0;
        scrollBottom = size.rows() - 1;
        positionCursor(0, 0);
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
            case 3 -> clearScrollback();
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
        if (newSize.columns() != size.columns()) {
            boolean[] stops = defaultTabStops(newSize.columns());
            System.arraycopy(tabStops, 0, stops, 0, Math.min(tabStops.length, stops.length));
            tabStops = stops;
        }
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
