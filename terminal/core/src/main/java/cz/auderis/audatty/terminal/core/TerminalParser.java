package cz.auderis.audatty.terminal.core;

import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Stateful VT-style output parser that turns bytes from a terminal stream into
 * mutations on a {@link TerminalScreen}.
 * <p>
 * The parser is intentionally small and terminal-core only: it knows how to
 * decode UTF-8 printable text, C0 controls, ESC commands, CSI commands, and the
 * subset of OSC/string-control sequences that Audatty exposes as semantic
 * events.
 * It does not perform SSH I/O, rendering, persistence, or UI decisions.
 * Callers provide listeners when they need an operation stream for presentation
 * mirrors or a semantic-event stream for features such as hyperlinks,
 * current-directory tracking, clipboard-request auditing, shell-integration
 * markers, mode changes, and parser limit warnings.
 * <p>
 * Parser instances keep escape-sequence state between calls to
 * {@link #accept(byte[])}.
 * This allows callers to feed arbitrary network chunks without aligning on
 * character or escape-sequence boundaries.
 */

@Slf4j
public final class TerminalParser implements TerminalStreamParser {

    private final TerminalScreen screen;
    private final TerminalParserOptions options;
    private final TerminalSemanticEventListener semanticEventListener;
    private final TerminalOperationListener operationListener;
    private final StringBuilder parameters;
    private final ByteArrayOutputStream printableBytes;
    private final ByteArrayOutputStream stringControlPayload;
    private State state;
    private TerminalStringControlKind stringControlKind;
    private int stringControlBytes;
    private boolean stringControlLimitExceeded;

    public TerminalParser(TerminalScreen screen) {
        this(screen, TerminalParserOptions.defaults(), TerminalSemanticEventListener.IGNORE);
    }

    public TerminalParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener
    ) {
        this(screen, options, semanticEventListener, TerminalOperationListener.IGNORE);
    }

    public TerminalParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener,
            TerminalOperationListener operationListener
    ) {
        this.screen = screen;
        this.options = options == null ? TerminalParserOptions.defaults() : options;
        this.semanticEventListener = semanticEventListener == null ? TerminalSemanticEventListener.IGNORE : semanticEventListener;
        this.operationListener = operationListener == null ? TerminalOperationListener.IGNORE : operationListener;
        this.state = State.GROUND;
        this.parameters = new StringBuilder();
        this.printableBytes = new ByteArrayOutputStream();
        this.stringControlPayload = new ByteArrayOutputStream();
        log.debug("Terminal parser created maxStringControlBytes={}", this.options.maxStringControlBytes());
    }

    /**
     * Parses semicolon-delimited CSI parameters using terminal-compatible
     * defaults.
     * <p>
     * Empty parameters and malformed numeric parameters are represented as zero
     * rather than rejected, matching the permissive behavior expected from
     * terminal emulators.
     * Colon subparameters are accepted syntactically but only their leading
     * numeric component is consumed by the commands currently implemented here.
     */
    private static List<Integer> parseParameters(String rawParameters) {
        if (rawParameters.isEmpty()) {
            return List.of();
        }
        List<Integer> result = new ArrayList<>();
        for (String token : rawParameters.split(";")) {
            if (token.isEmpty()) {
                result.add(0);
            } else {
                int colonIndex = token.indexOf(':');
                String numericToken = colonIndex >= 0 ? token.substring(0, colonIndex) : token;
                try {
                    result.add(Integer.parseInt(numericToken));
                } catch (NumberFormatException exception) {
                    log.trace("Terminal parser treated malformed CSI parameter as zero token={}", token, exception);
                    result.add(0);
                }
            }
        }
        return result;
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
     * Coordinates the osc command helper behavior for the surrounding workflow.
     */
    private static String oscCommand(String payload) {
        int delimiter = payload == null ? -1 : payload.indexOf(';');
        if (delimiter < 0) {
            return "";
        }
        return payload.substring(0, delimiter);
    }

    /**
     * Determines whether the buffered printable bytes end on a complete UTF-8
     * code point boundary.
     * <p>
     * Network reads can split a multibyte character across parser invocations.
     * Printable bytes are therefore accumulated until this method confirms that
     * decoding them will not synthesize replacement characters solely because a
     * later continuation byte has not arrived yet.
     */
    private static boolean isCompleteUtf8Prefix(byte[] bytes) {
        int expectedContinuationBytes = 0;
        for (byte rawByte : bytes) {
            int value = rawByte & 0xFF;
            if (expectedContinuationBytes == 0) {
                if ((value & 0b1000_0000) == 0) {
                    continue;
                } else if ((value & 0b1110_0000) == 0b1100_0000) {
                    expectedContinuationBytes = 1;
                } else if ((value & 0b1111_0000) == 0b1110_0000) {
                    expectedContinuationBytes = 2;
                } else if ((value & 0b1111_1000) == 0b1111_0000) {
                    expectedContinuationBytes = 3;
                } else {
                    return true;
                }
            } else if ((value & 0b1100_0000) == 0b1000_0000) {
                expectedContinuationBytes--;
            } else {
                return true;
            }
        }
        return expectedContinuationBytes == 0;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TerminalScreen screen() {
        return screen;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void accept(byte[] bytes) {
        for (byte rawByte : bytes) {
            acceptByte(rawByte & 0xFF);
        }
    }

    private void acceptByte(int value) {
        switch (state) {
            case GROUND -> acceptGroundByte(value);
            case ESCAPE -> acceptEscapeByte(value);
            case CHARSET_DESIGNATION -> state = State.GROUND;
            case CSI -> acceptCsiByte(value);
            case OSC -> acceptOscByte(value);
            case OSC_ESC -> acceptOscEscByte(value);
            case DCS -> acceptStringControlByte(value, State.DCS_ESC);
            case DCS_ESC -> acceptStringControlEscByte(value, State.DCS);
            case APC -> acceptStringControlByte(value, State.APC_ESC);
            case APC_ESC -> acceptStringControlEscByte(value, State.APC);
            case PM -> acceptStringControlByte(value, State.PM_ESC);
            case PM_ESC -> acceptStringControlEscByte(value, State.PM);
        }
    }

    /**
     * Processes a byte while the parser is in ground state.
     * Printable bytes are buffered for UTF-8 decoding, C0 controls are applied
     * immediately, and ESC starts one of the escape-sequence states.
     */
    private void acceptGroundByte(int value) {
        if (value == 0x1B) {
            flushPrintableBytes();
            state = State.ESCAPE;
        } else if (value < 0x20) {
            flushPrintableBytes();
            acceptControl(value);
        } else {
            printableBytes.write(value);
            flushPrintableBytesWhenComplete();
        }
    }

    /**
     * Accepts the accept control input and advances parser state.
     */
    private void acceptControl(int value) {
        switch (value) {
            case 0x00, 0x07 -> {
            }
            case 0x08 -> {
                emitOperation(TerminalOperation.control("backspace"));
                screen.backspace();
            }
            case 0x09 -> {
                emitOperation(TerminalOperation.control("tab"));
                screen.tab();
            }
            case 0x0A, 0x0B, 0x0C -> {
                emitOperation(TerminalOperation.control("line-feed"));
                screen.lineFeed();
            }
            case 0x0D -> {
                emitOperation(TerminalOperation.control("carriage-return"));
                screen.carriageReturn();
            }
            case 0x18, 0x1A -> state = State.GROUND;
            default -> {
            }
        }
    }

    /**
     * Accepts the accept escape byte input and advances parser state.
     */
    private void acceptEscapeByte(int value) {
        switch (value) {
            case '[' -> {
                parameters.setLength(0);
                state = State.CSI;
            }
            case ']' -> enterStringControl(TerminalStringControlKind.OSC, State.OSC);
            case 'P' -> enterStringControl(TerminalStringControlKind.DCS, State.DCS);
            case '_' -> enterStringControl(TerminalStringControlKind.APC, State.APC);
            case '^' -> enterStringControl(TerminalStringControlKind.PM, State.PM);
            case '(', ')', '*', '+', '-' -> state = State.CHARSET_DESIGNATION;
            case 'D' -> {
                emitOperation(TerminalOperation.control("index"));
                screen.lineFeed();
                state = State.GROUND;
            }
            case 'E' -> {
                emitOperation(TerminalOperation.control("next-line"));
                screen.lineFeed();
                screen.carriageReturn();
                state = State.GROUND;
            }
            case 'M' -> {
                emitOperation(TerminalOperation.control("reverse-index"));
                screen.reverseIndex();
                state = State.GROUND;
            }
            case '7' -> {
                emitOperation(TerminalOperation.simple(TerminalOperationType.SAVE_CURSOR));
                screen.saveCursor();
                state = State.GROUND;
            }
            case '8' -> {
                emitOperation(TerminalOperation.simple(TerminalOperationType.RESTORE_CURSOR));
                screen.restoreCursor();
                state = State.GROUND;
            }
            case '=' -> {
                emitOperation(TerminalOperation.mode("application-keypad", true));
                screen.setApplicationKeypad(true);
                state = State.GROUND;
            }
            case '>' -> {
                emitOperation(TerminalOperation.mode("application-keypad", false));
                screen.setApplicationKeypad(false);
                state = State.GROUND;
            }
            default -> state = State.GROUND;
        }
    }

    /**
     * Accumulates CSI parameter and intermediate bytes until a final byte is
     * reached, then dispatches the complete command.
     */
    private void acceptCsiByte(int value) {
        if ((value >= 0x30 && value <= 0x3F) || (value >= 0x20 && value <= 0x2F)) {
            parameters.append((char) value);
            return;
        }
        dispatchCsi((char) value, parameters.toString());
        parameters.setLength(0);
        state = State.GROUND;
    }

    /**
     * Accepts the accept osc byte input and advances parser state.
     */
    private void acceptOscByte(int value) {
        if (value == 0x07) {
            finishStringControl();
        } else if (value == 0x9C) {
            finishStringControl();
        } else if (value == 0x18 || value == 0x1A) {
            cancelStringControl();
        } else if (value == 0x1B) {
            state = State.OSC_ESC;
        } else {
            countStringControlByte(value);
        }
    }

    /**
     * Accepts the accept osc esc byte input and advances parser state.
     */
    private void acceptOscEscByte(int value) {
        if (value == '\\') {
            finishStringControl();
        } else if (value == 0x18 || value == 0x1A) {
            cancelStringControl();
        } else {
            countStringControlByte(0x1B);
            countStringControlByte(value);
            state = State.OSC;
        }
    }

    /**
     * Accepts the accept string control byte input and advances parser state.
     */
    private void acceptStringControlByte(int value, State escapeState) {
        if (value == 0x9C) {
            finishStringControl();
        } else if (value == 0x18 || value == 0x1A) {
            cancelStringControl();
        } else if (value == 0x1B) {
            state = escapeState;
        } else {
            countStringControlByte(value);
        }
    }

    /**
     * Accepts the accept string control esc byte input and advances parser state.
     */
    private void acceptStringControlEscByte(int value, State stringState) {
        if (value == '\\') {
            finishStringControl();
        } else if (value == 0x18 || value == 0x1A) {
            cancelStringControl();
        } else {
            countStringControlByte(0x1B);
            countStringControlByte(value);
            state = stringState;
        }
    }

    /**
     * Coordinates the enter string control helper behavior for the surrounding workflow.
     */
    private void enterStringControl(TerminalStringControlKind kind, State stringState) {
        stringControlKind = kind;
        stringControlBytes = 0;
        stringControlLimitExceeded = false;
        stringControlPayload.reset();
        state = stringState;
    }

    /**
     * Records one byte of a string-control payload while enforcing the parser's
     * configured maximum payload size.
     * <p>
     * Once the limit is exceeded the payload buffer is cleared and no further
     * payload bytes are retained for that string control, but the parser remains
     * in the string-control state until a normal terminator or cancellation byte
     * returns it to ground state.
     */
    private void countStringControlByte(int value) {
        stringControlBytes++;
        if (!stringControlLimitExceeded) {
            stringControlPayload.write(value);
        }
        if (!stringControlLimitExceeded && stringControlBytes > options.maxStringControlBytes()) {
            stringControlLimitExceeded = true;
            stringControlPayload.reset();
            log.warn("Terminal parser string control limit exceeded kind={} payloadBytes={} limit={}",
                    stringControlKind,
                    stringControlBytes,
                    options.maxStringControlBytes());
            semanticEventListener.onTerminalSemanticEvent(
                    TerminalSemanticEvent.parserLimitExceeded(stringControlKind, stringControlBytes));
        }
    }

    /**
     * Coordinates the finish string control helper behavior for the surrounding workflow.
     */
    private void finishStringControl() {
        if (!stringControlLimitExceeded && stringControlKind != null) {
            dispatchStringControl();
        }
        stringControlKind = null;
        stringControlBytes = 0;
        stringControlLimitExceeded = false;
        stringControlPayload.reset();
        state = State.GROUND;
    }

    /**
     * Returns whether cancel string control is true for the current state.
     */
    private void cancelStringControl() {
        stringControlKind = null;
        stringControlBytes = 0;
        stringControlLimitExceeded = false;
        stringControlPayload.reset();
        state = State.GROUND;
    }

    /**
     * Dispatches a completed string-control payload.
     * <p>
     * OSC sequences are interpreted because they carry terminal metadata used by
     * the application.
     * Other string-control families are intentionally surfaced only as
     * unsupported semantic events so callers can audit their presence without
     * this core parser executing device-control behavior.
     */
    private void dispatchStringControl() {
        if (stringControlKind != TerminalStringControlKind.OSC) {
            log.debug("Terminal parser ignored unsupported string control kind={} payloadBytes={}", stringControlKind, stringControlBytes);
            semanticEventListener.onTerminalSemanticEvent(
                    TerminalSemanticEvent.unsupportedStringControl(stringControlKind, stringControlBytes));
            return;
        }
        String payload = stringControlPayload.toString(StandardCharsets.UTF_8);
        if (!dispatchOscPayload(payload)) {
            log.debug("Terminal parser ignored unsupported OSC payload command={} payloadBytes={}", oscCommand(payload), stringControlBytes);
            semanticEventListener.onTerminalSemanticEvent(
                    TerminalSemanticEvent.unsupportedStringControl(stringControlKind, stringControlBytes));
        }
    }

    /**
     * Returns whether dispatch osc payload is true for the current state.
     */
    private boolean dispatchOscPayload(String payload) {
        int delimiter = payload.indexOf(';');
        if (delimiter < 0) {
            return false;
        }
        String command = payload.substring(0, delimiter);
        String value = payload.substring(delimiter + 1);
        if ("7".equals(command)) {
            return dispatchOsc7(value);
        }
        if ("8".equals(command)) {
            dispatchOsc8(value);
            return true;
        }
        if ("52".equals(command)) {
            dispatchOsc52(value);
            return true;
        }
        if ("133".equals(command)) {
            dispatchOsc133(value);
            return true;
        }
        return false;
    }

    /**
     * Returns whether dispatch osc7 is true for the current state.
     */
    private boolean dispatchOsc7(String value) {
        try {
            URI uri = new URI(value);
            if (!"file".equalsIgnoreCase(uri.getScheme())) {
                return false;
            }
            semanticEventListener.onTerminalSemanticEvent(
                    TerminalSemanticEvent.currentDirectory(
                            stringControlBytes,
                            value,
                            uri.getHost(),
                            uri.getPath()));
            return true;
        } catch (URISyntaxException exception) {
            log.debug("Terminal parser rejected OSC 7 current-directory URI value={}", value, exception);
            return false;
        }
    }

    /**
     * Coordinates the dispatch osc8 helper behavior for the surrounding workflow.
     */
    private void dispatchOsc8(String value) {
        int delimiter = value.indexOf(';');
        String parameters = delimiter < 0 ? value : value.substring(0, delimiter);
        String uri = delimiter < 0 ? "" : value.substring(delimiter + 1);
        semanticEventListener.onTerminalSemanticEvent(
                TerminalSemanticEvent.hyperlink(
                        stringControlBytes,
                        uri,
                        hyperlinkId(parameters),
                        !uri.isBlank(),
                        screen.cursor()
                              .column(),
                        screen.cursor()
                              .row()));
    }

    /**
     * Coordinates the hyperlink id helper behavior for the surrounding workflow.
     */
    private String hyperlinkId(String parameters) {
        for (String parameter : parameters.split(":")) {
            int equals = parameter.indexOf('=');
            if (equals > 0 && "id".equals(parameter.substring(0, equals))) {
                return parameter.substring(equals + 1);
            }
        }
        return "";
    }

    /**
     * Coordinates the dispatch osc52 helper behavior for the surrounding workflow.
     */
    private void dispatchOsc52(String value) {
        int delimiter = value.indexOf(';');
        String selection = delimiter < 0 ? value : value.substring(0, delimiter);
        String encodedPayload = delimiter < 0 ? "" : value.substring(delimiter + 1);
        semanticEventListener.onTerminalSemanticEvent(
                TerminalSemanticEvent.clipboardRequest(stringControlBytes, selection, encodedPayload.length(), encodedPayload));
    }

    /**
     * Coordinates the dispatch osc133 helper behavior for the surrounding workflow.
     */
    private void dispatchOsc133(String value) {
        int delimiter = value.indexOf(';');
        String marker = delimiter < 0 ? value : value.substring(0, delimiter);
        String markerParameters = delimiter < 0 ? "" : value.substring(delimiter + 1);
        semanticEventListener.onTerminalSemanticEvent(
                TerminalSemanticEvent.shellIntegrationMarker(stringControlBytes, marker, markerParameters));
    }

    /**
     * Applies one completed CSI command to the screen and emits the matching
     * operation or semantic event when the command changes observable terminal
     * state.
     * <p>
     * Unsupported CSI commands are ignored rather than treated as fatal parser
     * errors, which mirrors normal terminal-emulator tolerance for application
     * output from different terminal families.
     */
    private void dispatchCsi(char finalByte, String rawParameters) {
        boolean privateMode = rawParameters.startsWith("?");
        String parameterText = privateMode ? rawParameters.substring(1) : rawParameters;
        List<Integer> values = parseParameters(parameterText);
        switch (finalByte) {
            case '@' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.withCount(TerminalOperationType.INSERT_CHARACTERS, count));
                screen.insertCharacters(count);
            }
            case 'A' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.cursorMove(0, -count));
                screen.moveCursorBy(0, -count);
            }
            case 'B' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.cursorMove(0, count));
                screen.moveCursorBy(0, count);
            }
            case 'C' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.cursorMove(count, 0));
                screen.moveCursorBy(count, 0);
            }
            case 'D' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.cursorMove(-count, 0));
                screen.moveCursorBy(-count, 0);
            }
            case 'E' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.cursorMove(0, count));
                emitOperation(TerminalOperation.control("carriage-return"));
                screen.moveCursorBy(0, count);
                screen.carriageReturn();
            }
            case 'F' -> {
                final int count = oneBased(values, 0);
                emitOperation(TerminalOperation.cursorMove(0, -count));
                emitOperation(TerminalOperation.control("carriage-return"));
                screen.moveCursorBy(0, -count);
                screen.carriageReturn();
            }
            case 'G' -> {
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
                screen.moveCursorTo(column, row);
            }
            case 'd' -> {
                final int column = screen.cursor()
                                         .column();
                final int row = oneBased(values, 0) - 1;
                emitOperation(TerminalOperation.cursorPosition(column, row));
                screen.moveCursorTo(column, row);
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
                emitOperation(new TerminalOperation(TerminalOperationType.SCROLL, java.util.Map.of("count", countText, "direction", "down")));
                screen.scrollDown(count);
            }
            case 'r' -> applyScrollRegion(values);
            case 'q' -> applyCursorShape(rawParameters);
            case 's' -> {
                emitOperation(TerminalOperation.simple(TerminalOperationType.SAVE_CURSOR));
                screen.saveCursor();
            }
            case 'u' -> {
                emitOperation(TerminalOperation.simple(TerminalOperationType.RESTORE_CURSOR));
                screen.restoreCursor();
            }
            case 'm' -> applySgr(values);
            case 'h' -> applyPrivateMode(privateMode, values, true);
            case 'l' -> applyPrivateMode(privateMode, values, false);
            default -> {
            }
        }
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
        int bottom = valueOrDefault(values, 1, screen.size()
                                                     .rows()) - 1;
        emitOperation(new TerminalOperation(TerminalOperationType.SCROLL_REGION, java.util.Map.of(
                "top", Integer.toString(top),
                "bottom", Integer.toString(bottom))));
        screen.setScrollRegion(top, bottom);
    }

    /**
     * Applies DEC private mode changes that affect input encoding, rendering,
     * paste wrapping, mouse reporting, or alternate-screen behavior.
     * Non-private modes and unsupported private-mode numbers are ignored.
     */
    private void applyPrivateMode(boolean privateMode, List<Integer> values, boolean enabled) {
        if (!privateMode) {
            return;
        }
        for (int value : values) {
            if (value == 1) {
                emitOperation(TerminalOperation.mode("application-cursor-keys", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("application-cursor-keys", enabled));
                screen.setApplicationCursorKeys(enabled);
            } else if (value == 1004) {
                emitOperation(TerminalOperation.mode("focus-reporting", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("focus-reporting", enabled));
                screen.setFocusReporting(enabled);
            } else if (value == 2026) {
                emitOperation(TerminalOperation.mode("synchronized-output", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("synchronized-output", enabled));
                screen.setSynchronizedOutput(enabled);
            } else if (value == 25) {
                emitOperation(TerminalOperation.mode("cursor-visible", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("cursor-visible", enabled));
                screen.setCursorVisible(enabled);
            } else if (value == 1000) {
                emitOperation(TerminalOperation.mode("mouse-normal", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("mouse-normal", enabled));
                screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.NORMAL : TerminalMouseTrackingMode.NONE);
            } else if (value == 1002) {
                emitOperation(TerminalOperation.mode("mouse-button-event", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("mouse-button-event", enabled));
                screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.BUTTON_EVENT : TerminalMouseTrackingMode.NONE);
            } else if (value == 1003) {
                emitOperation(TerminalOperation.mode("mouse-any-event", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("mouse-any-event", enabled));
                screen.setMouseTrackingMode(enabled ? TerminalMouseTrackingMode.ANY_EVENT : TerminalMouseTrackingMode.NONE);
            } else if (value == 1006) {
                emitOperation(TerminalOperation.mode("sgr-mouse", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("sgr-mouse", enabled));
                screen.setSgrMouseMode(enabled);
            } else if (value == 1007) {
                emitOperation(TerminalOperation.mode("alternate-scroll", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("alternate-scroll", enabled));
                screen.setAlternateScrollMode(enabled);
            } else if (value == 2004) {
                emitOperation(TerminalOperation.mode("bracketed-paste", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("bracketed-paste", enabled));
                screen.setBracketedPaste(enabled);
            } else if (value == 47 || value == 1047 || value == 1049) {
                emitOperation(TerminalOperation.mode("alternate-screen", enabled));
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("alternate-screen", enabled));
                screen.setAlternateScreen(enabled);
            } else {
                log.trace("Terminal parser ignored unsupported private mode value={} enabled={}", value, enabled);
            }
        }
    }

    /**
     * Applies SGR parameters to the current text style.
     * <p>
     * The implementation supports reset, common text attributes, ANSI indexed
     * colors, bright colors, 256-color indexed forms, and 24-bit RGB forms.
     * Unknown style codes are ignored so a later supported code in the same
     * sequence can still take effect.
     */
    private void applySgr(List<Integer> values) {
        List<Integer> codes = values.isEmpty() ? List.of(0) : values;
        TerminalTextStyle style = screen.currentStyle();
        for (int index = 0; index < codes.size(); index++) {
            int code = codes.get(index);
            if (code == 0) {
                style = TerminalTextStyle.defaults();
            } else if (code == 1) {
                style = style.withBold(true);
            } else if (code == 2) {
                style = style.withFaint(true);
            } else if (code == 3) {
                style = style.withItalic(true);
            } else if (code == 4) {
                style = style.withUnderline(true);
            } else if (code == 9) {
                style = style.withStrikethrough(true);
            } else if (code == 7) {
                style = style.withInverse(true);
            } else if (code == 23) {
                style = style.withItalic(false);
            } else if (code == 22) {
                style = style.withBold(false)
                             .withFaint(false);
            } else if (code == 24) {
                style = style.withUnderline(false);
            } else if (code == 29) {
                style = style.withStrikethrough(false);
            } else if (code == 27) {
                style = style.withInverse(false);
            } else if (code >= 30 && code <= 37) {
                style = style.withForeground(TerminalColor.indexed(code - 30));
            } else if (code == 39) {
                style = style.withForeground(TerminalColor.defaults());
            } else if (code >= 40 && code <= 47) {
                style = style.withBackground(TerminalColor.indexed(code - 40));
            } else if (code == 49) {
                style = style.withBackground(TerminalColor.defaults());
            } else if (code >= 90 && code <= 97) {
                style = style.withForeground(TerminalColor.indexed(code - 90 + 8));
            } else if (code >= 100 && code <= 107) {
                style = style.withBackground(TerminalColor.indexed(code - 100 + 8));
            } else if ((code == 38 || code == 48) && index + 2 < codes.size() && codes.get(index + 1) == 5) {
                TerminalColor color = TerminalColor.indexed(codes.get(index + 2));
                style = code == 38 ? style.withForeground(color) : style.withBackground(color);
                index += 2;
            } else if ((code == 38 || code == 48) && index + 4 < codes.size() && codes.get(index + 1) == 2) {
                TerminalColor color = TerminalColor.rgb(codes.get(index + 2), codes.get(index + 3), codes.get(index + 4));
                style = code == 38 ? style.withForeground(color) : style.withBackground(color);
                index += 4;
            }
        }
        emitOperation(TerminalOperation.style(style));
        screen.setCurrentStyle(style);
    }

    /**
     * Applies the apply cursor shape operation to the current state.
     */
    private void applyCursorShape(String rawParameters) {
        String normalized = rawParameters.replace(" ", "");
        List<Integer> values = parseParameters(normalized);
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

    /**
     * Flushes buffered printable bytes only when the buffer ends at a complete
     * UTF-8 boundary.
     */
    private void flushPrintableBytesWhenComplete() {
        byte[] bytes = printableBytes.toByteArray();
        if (!isCompleteUtf8Prefix(bytes)) {
            return;
        }
        printableBytes.reset();
        String text = screenText(bytes);
        emitOperation(TerminalOperation.printText(text));
        text.codePoints()
            .forEach(screen::putCodePoint);
    }

    /**
     * Forces any pending printable bytes into the screen before a control or
     * escape sequence is processed.
     */
    private void flushPrintableBytes() {
        if (printableBytes.size() == 0) {
            return;
        }
        byte[] bytes = printableBytes.toByteArray();
        printableBytes.reset();
        String text = screenText(bytes);
        emitOperation(TerminalOperation.printText(text));
        text.codePoints()
            .forEach(screen::putCodePoint);
    }

    private void emitOperation(TerminalOperation operation) {
        operationListener.onTerminalOperation(operation);
    }

    private void emitSemanticEvent(TerminalSemanticEvent event) {
        log.trace("Terminal semantic event emitted type={} payloadBytes={}", event.type(), event.payloadBytes());
        semanticEventListener.onTerminalSemanticEvent(event);
    }

    private String screenText(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * Enumerates state values used by terminal core behavior.
     */
    private enum State {
        GROUND,
        ESCAPE,
        CHARSET_DESIGNATION,
        CSI,
        OSC,
        OSC_ESC,
        DCS,
        DCS_ESC,
        APC,
        APC_ESC,
        PM,
        PM_ESC
    }
}
