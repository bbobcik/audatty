package cz.auderis.audatty.terminal.core;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static cz.auderis.audatty.terminal.core.TerminalParser.*;

/** Applies completed CSI commands and emits their observable effects in order. */
@Slf4j
final class TerminalCsiHandler {
    private final TerminalScreen screen;
    private final Consumer<TerminalOperation> operations;
    private final Consumer<TerminalSemanticEvent> events;
    private final Consumer<String> replies;

    TerminalCsiHandler(TerminalScreen screen, Consumer<TerminalOperation> operations,
                       Consumer<TerminalSemanticEvent> events, Consumer<String> replies) {
        this.screen = screen;
        this.operations = operations;
        this.events = events;
        this.replies = replies;
    }

    private void emitOperation(TerminalOperation operation) { operations.accept(operation); }
    private void emitSemanticEvent(TerminalSemanticEvent event) { events.accept(event); }
    private void reply(String sequence) { replies.accept(sequence); }

    /**
     * Flattens parameters to their main values, mapping omitted values to zero.
     */
    private static List<Integer> mainValues(List<int[]> parameters) {
        List<Integer> values = new ArrayList<>(parameters.size());
        for (int[] parameter : parameters) {
            values.add(Math.max(0, parameter[0]));
        }
        return values;
    }

    private static int oneBased(List<Integer> values, int index) {
        int value = valueOrDefault(values, index, 1);
        return value <= 0 ? 1 : value;
    }

    /**
     * Returns a CSI parameter by position, or the command-specific default when
     * the sequence omitted that parameter.
     */
    private static int valueOrDefault(List<Integer> values, int index, int defaultValue) {
        if (index >= values.size()) {
            return defaultValue;
        }
        return values.get(index);
    }

    /**
     * Applies one completed CSI command to the screen and emits the matching
     * operation or semantic event when the command changes observable terminal
     * state.
     * <p>
     * The private prefix and intermediate bytes are part of the command
     * identity: for example {@code CSI > 4 ; 2 m} (xterm modifyOtherKeys) is
     * not SGR and {@code CSI ? u} (kitty keyboard query) is not restore-cursor.
     * Unsupported commands are ignored rather than treated as fatal parser
     * errors, which mirrors normal terminal-emulator tolerance for application
     * output from different terminal families.
     */
    void dispatchCsi(char finalByte, char prefix, String rawParameters, String intermediate) {
        List<int[]> parsed = parseParameters(rawParameters);
        List<Integer> values = mainValues(parsed);
        if (prefix == 0 && intermediate.isEmpty()) {
            dispatchStandardCsi(finalByte, parsed, values);
        } else if (prefix == '?' && intermediate.isEmpty()) {
            switch (finalByte) {
                case 'h' -> applyPrivateMode(values, true);
                case 'l' -> applyPrivateMode(values, false);
                case 'n' -> deviceStatusReport(values, true);
                case 'J' -> {
                    final int mode = valueOrDefault(values, 0, 0);
                    emitOperation(TerminalOperation.withCount(TerminalOperationType.ERASE_DISPLAY, mode));
                    screen.eraseDisplay(mode);
                }
                case 'K' -> {
                    final int mode = valueOrDefault(values, 0, 0);
                    emitOperation(TerminalOperation.withCount(TerminalOperationType.ERASE_LINE, mode));
                    screen.eraseLine(mode);
                }
                default -> ignoredCsi(finalByte, prefix, intermediate);
            }
        } else if (prefix == '>' && intermediate.isEmpty() && finalByte == 'c') {
            if (valueOrDefault(values, 0, 0) == 0) {
                reply(SECONDARY_DEVICE_ATTRIBUTES);
            }
        } else if (prefix == '>' && intermediate.isEmpty() && finalByte == 'q') {
            if (valueOrDefault(values, 0, 0) == 0) {
                reply(TERMINAL_VERSION);
            }
        } else if (prefix == 0 && " ".equals(intermediate) && finalByte == 'q') {
            applyCursorShape(values);
        } else if (prefix == 0 && "!".equals(intermediate) && finalByte == 'p') {
            emitOperation(TerminalOperation.control("soft-reset"));
            screen.softReset();
        } else if ("$".equals(intermediate) && finalByte == 'p' && (prefix == 0 || prefix == '?')) {
            reportMode(prefix == '?', valueOrDefault(values, 0, 0));
        } else {
            ignoredCsi(finalByte, prefix, intermediate);
        }
    }

    private void ignoredCsi(char finalByte, char prefix, String intermediate) {
        log.trace("Terminal parser ignored CSI prefix={} intermediates={} final={}",
                prefix == 0 ? "" : Character.toString(prefix),
                intermediate,
                finalByte);
    }

    /**
     * Dispatches CSI commands that have neither a private prefix nor
     * intermediate bytes.
     */
    private void dispatchStandardCsi(char finalByte, List<int[]> parsed, List<Integer> values) {
        switch (finalByte) {
            case '@' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.INSERT_CHARACTERS, count));
                screen.insertCharacters(count);
            }
            case 'A' -> moveRelative(0, -oneBased(values, 0));
            case 'B', 'e' -> moveRelative(0, oneBased(values, 0));
            case 'C', 'a' -> moveRelative(oneBased(values, 0), 0);
            case 'D' -> moveRelative(-oneBased(values, 0), 0);
            case 'E' -> {
                moveRelative(0, oneBased(values, 0));
                emitOperation(TerminalOperation.control("carriage-return"));
                screen.carriageReturn();
            }
            case 'F' -> {
                moveRelative(0, -oneBased(values, 0));
                emitOperation(TerminalOperation.control("carriage-return"));
                screen.carriageReturn();
            }
            case 'G', '`' -> {
                final int column = oneBased(values, 0) - 1;
                final int row = screen.cursor()
                                      .row();
                emitOperation(TerminalOperation.cursorPosition(column, row));
                screen.moveCursorTo(column, row);
            }
            case 'H', 'f' -> {
                final int column = oneBased(values, 1) - 1;
                final int row = oneBased(values, 0) - 1;
                emitOperation(TerminalOperation.cursorPosition(column, row));
                screen.positionCursor(column, row);
            }
            case 'd' -> {
                final int column = screen.cursor()
                                         .column();
                final int row = oneBased(values, 0) - 1;
                emitOperation(TerminalOperation.cursorPosition(column, row));
                screen.positionCursor(column, row);
            }
            case 'I' -> {
                emitOperation(TerminalOperation.control("tab"));
                screen.tabForward(oneBased(values, 0));
            }
            case 'Z' -> {
                emitOperation(TerminalOperation.control("back-tab"));
                screen.tabBackward(oneBased(values, 0));
            }
            case 'g' -> {
                emitOperation(TerminalOperation.control("clear-tab-stop"));
                screen.clearTabStops(valueOrDefault(values, 0, 0));
            }
            case 'J' -> {
                final int mode = valueOrDefault(values, 0, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.ERASE_DISPLAY, mode));
                screen.eraseDisplay(mode);
            }
            case 'K' -> {
                final int mode = valueOrDefault(values, 0, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.ERASE_LINE, mode));
                screen.eraseLine(mode);
            }
            case 'X' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.ERASE_CHARACTERS, count));
                screen.eraseCharacters(count);
            }
            case 'L' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.INSERT_LINES, count));
                screen.insertLines(count);
            }
            case 'M' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.DELETE_LINES, count));
                screen.deleteLines(count);
            }
            case 'P' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.DELETE_CHARACTERS, count));
                screen.deleteCharacters(count);
            }
            case 'S' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.SCROLL, count));
                screen.scrollUp(count);
            }
            case 'T' -> {
                final int count = oneBased(values, 0);
                final String countText = Integer.toString(count);
                emitOperation(new TerminalOperation(TerminalOperationType.SCROLL, Map.of("count", countText, "direction", "down")));
                screen.scrollDown(count);
            }
            case 'b' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.REPEAT_CHARACTER, count));
                screen.repeatLastCharacter(count);
            }
            case 'c' -> {
                if (valueOrDefault(values, 0, 0) == 0) {
                    reply(PRIMARY_DEVICE_ATTRIBUTES);
                }
            }
            case 'n' -> deviceStatusReport(values, false);
            case 'r' -> applyScrollRegion(values);
            case 's' -> {
                if (values.isEmpty()) {
                    emitOperation(TerminalOperation.simple(TerminalOperationType.SAVE_CURSOR));
                    screen.saveCursor();
                }
            }
            case 'u' -> {
                if (values.isEmpty()) {
                    emitOperation(TerminalOperation.simple(TerminalOperationType.RESTORE_CURSOR));
                    screen.restoreCursor();
                }
            }
            case 't' -> windowOperation(values);
            case 'm' -> applySgr(parsed);
            case 'h' -> applyAnsiMode(values, true);
            case 'l' -> applyAnsiMode(values, false);
            default -> ignoredCsi(finalByte, (char) 0, "");
        }
    }

    private void moveRelative(int columns, int rows) {
        emitOperation(TerminalOperation.cursorMove(columns, rows));
        screen.moveCursorBy(columns, rows);
    }

    /**
     * Answers DSR 5 (operating status) and DSR 6 (cursor position report);
     * the DEC-private form {@code CSI ? 6 n} answers with {@code CSI ? r ; c R}.
     */
    private void deviceStatusReport(List<Integer> values, boolean decPrivate) {
        switch (valueOrDefault(values, 0, 0)) {
            case 5 -> {
                if (!decPrivate) {
                    reply("\u001B[0n");
                }
            }
            case 6 -> reply("\u001B[" + (decPrivate ? "?" : "")
                    + (screen.reportedCursorRow() + 1) + ';'
                    + (screen.cursor()
                             .column() + 1) + 'R');
            default -> {
            }
        }
    }

    /**
     * Answers XTWINOPS 18 (text area size in characters); other window
     * operations are ignored.
     */
    private void windowOperation(List<Integer> values) {
        if (valueOrDefault(values, 0, 0) == 18) {
            reply("\u001B[8;" + screen.size()
                                      .rows() + ';' + screen.size()
                                                            .columns() + 't');
        }
    }

    /**
     * Answers DECRQM with 1 (set), 2 (reset), or 0 (not recognized).
     */
    private void reportMode(boolean decPrivate, int mode) {
        final Optional<Boolean> state = decPrivate ? privateModeState(mode) : ansiModeState(mode);
        final int status = state.map(enabled -> enabled ? 1 : 2)
                                .orElse(0);
        reply("\u001B[" + (decPrivate ? "?" : "") + mode + ';' + status + "$y");
    }

    private Optional<Boolean> ansiModeState(int mode) {
        return switch (mode) {
            case 4 -> Optional.of(screen.insertMode());
            case 20 -> Optional.of(false);
            default -> Optional.empty();
        };
    }

    private Optional<Boolean> privateModeState(int mode) {
        return switch (mode) {
            case 1 -> Optional.of(screen.applicationCursorKeys());
            case 6 -> Optional.of(screen.originMode());
            case 7 -> Optional.of(screen.autoWrap());
            case 25 -> Optional.of(screen.cursor()
                                         .visible());
            case 47, 1047, 1049 -> Optional.of(screen.alternateScreen());
            case 1000 -> Optional.of(screen.mouseTrackingMode() == TerminalMouseTrackingMode.NORMAL);
            case 1002 -> Optional.of(screen.mouseTrackingMode() == TerminalMouseTrackingMode.BUTTON_EVENT);
            case 1003 -> Optional.of(screen.mouseTrackingMode() == TerminalMouseTrackingMode.ANY_EVENT);
            case 1004 -> Optional.of(screen.focusReporting());
            case 1006 -> Optional.of(screen.sgrMouseMode());
            case 1007 -> Optional.of(screen.alternateScrollMode());
            case 2004 -> Optional.of(screen.bracketedPaste());
            case 2026 -> Optional.of(screen.synchronizedOutput());
            default -> Optional.empty();
        };
    }

    /**
     * Applies the apply scroll region operation to the current state.
     */
    private void applyScrollRegion(List<Integer> values) {
        if (values.isEmpty()) {
            emitOperation(TerminalOperation.simple(TerminalOperationType.SCROLL_REGION));
            screen.resetScrollRegion();
            return;
        }
        int top = oneBased(values, 0) - 1;
        int bottomValue = valueOrDefault(values, 1, 0);
        int bottom = (bottomValue <= 0 ? screen.size()
                                               .rows() : bottomValue) - 1;
        emitOperation(new TerminalOperation(TerminalOperationType.SCROLL_REGION, Map.of(
                "top", Integer.toString(top),
                "bottom", Integer.toString(bottom))));
        screen.setScrollRegion(top, bottom);
    }

    /**
     * Applies ANSI (non-private) modes: IRM (4).
     */
    private void applyAnsiMode(List<Integer> values, boolean enabled) {
        for (int value : values) {
            if (value == 4) {
                emitOperation(TerminalOperation.mode("insert", enabled));
                screen.setInsertMode(enabled);
            } else {
                log.trace("Terminal parser ignored unsupported ANSI mode value={} enabled={}", value, enabled);
            }
        }
    }

    /**
     * Applies DEC private mode changes that affect input encoding, rendering,
     * paste wrapping, mouse reporting, or alternate-screen behavior.
     * Unsupported private-mode numbers are ignored.
     */
    private void applyPrivateMode(List<Integer> values, boolean enabled) {
        for (int value : values) {
            switch (value) {
                case 1 -> changeMode("application-cursor-keys", enabled, () -> screen.setApplicationCursorKeys(enabled));
                case 6 -> changeMode("origin", enabled, () -> screen.setOriginMode(enabled));
                case 7 -> changeMode("auto-wrap", enabled, () -> screen.setAutoWrap(enabled));
                case 25 -> changeMode("cursor-visible", enabled, () -> screen.setCursorVisible(enabled));
                case 9, 1000 -> changeMode("mouse-normal", enabled,
                        () -> screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.NORMAL : TerminalMouseTrackingMode.NONE));
                case 1002 -> changeMode("mouse-button-event", enabled,
                        () -> screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.BUTTON_EVENT : TerminalMouseTrackingMode.NONE));
                case 1003 -> changeMode("mouse-any-event", enabled,
                        () -> screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.ANY_EVENT : TerminalMouseTrackingMode.NONE));
                case 1004 -> changeMode("focus-reporting", enabled, () -> screen.setFocusReporting(enabled));
                case 1006 -> changeMode("sgr-mouse", enabled, () -> screen.setSgrMouseMode(enabled));
                case 1007 -> changeMode("alternate-scroll", enabled, () -> screen.setAlternateScrollMode(enabled));
                case 2004 -> changeMode("bracketed-paste", enabled, () -> screen.setBracketedPaste(enabled));
                case 2026 -> changeMode("synchronized-output", enabled, () -> screen.setSynchronizedOutput(enabled));
                case 47, 1047 -> changeMode("alternate-screen", enabled, () -> screen.setAlternateScreen(enabled));
                case 1049 -> changeMode("alternate-screen", enabled, () -> {
                    if (enabled) {
                        if (!screen.alternateScreen()) {
                            screen.saveCursor();
                        }
                        screen.setAlternateScreen(true);
                        screen.eraseDisplay(2);
                    } else if (screen.alternateScreen()) {
                        screen.setAlternateScreen(false);
                        screen.restoreCursor();
                    }
                });
                default -> log.trace("Terminal parser ignored unsupported private mode value={} enabled={}", value, enabled);
            }
        }
    }

    private void changeMode(String name, boolean enabled, Runnable change) {
        emitOperation(TerminalOperation.mode(name, enabled));
        emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged(name, enabled));
        change.run();
    }

    private void applySgr(List<int[]> parsed) {
        TerminalTextStyle style = TerminalSgr.apply(parsed, screen.currentStyle());
        emitOperation(TerminalOperation.style(style));
        screen.setCurrentStyle(style);
    }

    /**
     * Applies DECSCUSR ({@code CSI Ps SP q}) cursor-shape changes.
     */
    private void applyCursorShape(List<Integer> values) {
        int shape = valueOrDefault(values, 0, 0);
        emitOperation(TerminalOperation.withCount(TerminalOperationType.CURSOR_SHAPE, shape));
        TerminalCursorShape cursorShape = switch (shape) {
            case 1, 2 -> TerminalCursorShape.BLOCK;
            case 3, 4 -> TerminalCursorShape.UNDERLINE;
            case 5, 6 -> TerminalCursorShape.BAR;
            default -> TerminalCursorShape.DEFAULT;
        };
        emitSemanticEvent(TerminalSemanticEvent.cursorShapeChanged(cursorShape.name()));
        screen.setCursorShape(cursorShape);
    }

}
