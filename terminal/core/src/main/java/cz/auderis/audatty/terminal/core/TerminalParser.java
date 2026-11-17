package cz.auderis.audatty.terminal.core;

import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Stateful VT-style output parser that turns bytes from a terminal stream into
 * mutations on a {@link TerminalScreen}.
 * <p>
 * The parser follows the DEC/xterm state machine: ESC and CSI sequences collect
 * a private-parameter prefix ({@code < = > ?}), numeric parameters with colon
 * subparameters, and intermediate bytes before the final byte selects a
 * command.
 * C0 controls received inside an escape or control sequence are executed
 * without aborting it, CAN and SUB cancel it, and ESC aborts it and starts a
 * new escape sequence.
 * Printable text is decoded as UTF-8, so bytes {@code 0x80-0x9F} are treated as
 * UTF-8 continuation bytes rather than C1 controls.
 * <p>
 * The parser knows how to decode printable text, C0 controls, ESC commands, CSI
 * commands, and the subset of OSC/string-control sequences that Audatty exposes
 * as semantic events.
 * Queries such as device attributes, cursor position, mode reports, and color
 * queries are answered through a {@link TerminalHostResponder}.
 * It does not perform SSH I/O, rendering, persistence, or UI decisions.
 * <p>
 * Parser instances keep escape-sequence state between calls to
 * {@link #accept(byte[])}.
 * This allows callers to feed arbitrary network chunks without aligning on
 * character or escape-sequence boundaries.
 */

@Slf4j
public final class TerminalParser implements TerminalStreamParser {

    /**
     * Primary device attributes: VT220-class terminal with ANSI color.
     */
    static final String PRIMARY_DEVICE_ATTRIBUTES = "\u001B[?62;22c";

    /**
     * Secondary device attributes: VT220 identity, firmware 10, no ROM cartridge.
     */
    static final String SECONDARY_DEVICE_ATTRIBUTES = "\u001B[>1;10;0c";

    /**
     * XTVERSION reply naming the terminal implementation.
     */
    static final String TERMINAL_VERSION = "\u001BP>|Audatty\u001B\\";

    private static final int MAX_CSI_PARAMETER_CHARACTERS = 256;
    static final int MAX_INTERMEDIATE_CHARACTERS = 16;

    private final TerminalScreen screen;
    private final TerminalParserOptions options;
    private final TerminalSemanticEventListener semanticEventListener;
    private final TerminalOperationListener operationListener;
    private final TerminalHostResponder hostResponder;
    private final TerminalOscHandler oscHandler;
    private final TerminalCsiHandler csiHandler;
    private final StringBuilder parameters;
    private final StringBuilder intermediates;
    private final ByteArrayOutputStream printableBytes;
    private final ByteArrayOutputStream stringControlPayload;
    private State state;
    private char csiPrefix;
    private boolean csiIgnored;
    private boolean escapeIgnored;
    private TerminalStringControlKind stringControlKind;
    private int stringControlBytes;
    private boolean stringControlLimitExceeded;
    private String stringControlTerminator;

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
        this(screen, options, semanticEventListener, operationListener, TerminalHostResponder.IGNORE);
    }

    public TerminalParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener,
            TerminalOperationListener operationListener,
            TerminalHostResponder hostResponder
    ) {
        this.screen = screen;
        this.options = options == null ? TerminalParserOptions.defaults() : options;
        this.semanticEventListener = semanticEventListener == null ? TerminalSemanticEventListener.IGNORE : semanticEventListener;
        this.operationListener = operationListener == null ? TerminalOperationListener.IGNORE : operationListener;
        this.hostResponder = hostResponder == null ? TerminalHostResponder.IGNORE : hostResponder;
        this.oscHandler = new TerminalOscHandler(screen, this.semanticEventListener, this.hostResponder,
                this::emitSemanticEvent, this::reply, () -> stringControlTerminator);
        this.csiHandler = new TerminalCsiHandler(screen, this::emitOperation, this::emitSemanticEvent, this::reply);
        this.state = State.GROUND;
        this.parameters = new StringBuilder();
        this.intermediates = new StringBuilder();
        this.printableBytes = new ByteArrayOutputStream();
        this.stringControlPayload = new ByteArrayOutputStream();
        log.debug("Terminal parser created maxStringControlBytes={}", this.options.maxStringControlBytes());
    }

    /**
     * Parses semicolon-delimited CSI parameters with colon subparameters.
     * <p>
     * Each parameter is returned as an array whose first element is the main
     * value and whose following elements are colon subparameters.
     * Empty and malformed values are represented as {@code -1} so commands can
     * apply their own defaults.
     */
    static List<int[]> parseParameters(String rawParameters) {
        if (rawParameters.isEmpty()) {
            return List.of();
        }
        List<int[]> result = new ArrayList<>();
        for (String token : rawParameters.split(";", -1)) {
            String[] parts = token.split(":", -1);
            int[] values = new int[parts.length];
            for (int index = 0; index < parts.length; index++) {
                values[index] = parseNumber(parts[index]);
            }
            result.add(values);
        }
        return result;
    }

    private static int parseNumber(String text) {
        if (text.isEmpty()) {
            return -1;
        }
        int value = 0;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character < '0' || character > '9') {
                return -1;
            }
            value = Math.min(value * 10 + (character - '0'), 999_999);
        }
        return value;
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
        flushPrintableBytesWhenComplete();
    }

    private void acceptByte(int value) {
        switch (state) {
            case GROUND -> acceptGroundByte(value);
            case ESCAPE -> acceptEscapeByte(value);
            case ESCAPE_INTERMEDIATE -> acceptEscapeIntermediateByte(value);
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
            enterEscape();
        } else if (value < 0x20) {
            flushPrintableBytes();
            acceptControl(value);
        } else if (value == 0x7F) {
            flushPrintableBytes();
        } else {
            printableBytes.write(value);
        }
    }

    private void enterEscape() {
        intermediates.setLength(0);
        escapeIgnored = false;
        state = State.ESCAPE;
    }

    /**
     * Executes a C0 control.
     * CAN and SUB return the parser to ground state from any sequence state.
     */
    private void acceptControl(int value) {
        switch (value) {
            case 0x07 -> {
                emitOperation(TerminalOperation.control("bell"));
                emitSemanticEvent(TerminalSemanticEvent.bell());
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
                screen.outputLineFeed();
            }
            case 0x0D -> {
                emitOperation(TerminalOperation.control("carriage-return"));
                screen.carriageReturn();
            }
            case 0x0E -> {
                emitOperation(TerminalOperation.control("shift-out"));
                screen.invokeCharset(1);
            }
            case 0x0F -> {
                emitOperation(TerminalOperation.control("shift-in"));
                screen.invokeCharset(0);
            }
            case 0x18, 0x1A -> state = State.GROUND;
            default -> {
            }
        }
    }

    /**
     * Processes the first byte after ESC.
     */
    private void acceptEscapeByte(int value) {
        if (value == 0x1B) {
            enterEscape();
            return;
        }
        if (value < 0x20) {
            acceptControl(value);
            return;
        }
        if (value >= 0x20 && value <= 0x2F) {
            intermediates.append((char) value);
            state = State.ESCAPE_INTERMEDIATE;
            return;
        }
        state = State.GROUND;
        switch (value) {
            case '[' -> {
                parameters.setLength(0);
                intermediates.setLength(0);
                csiPrefix = 0;
                csiIgnored = false;
                state = State.CSI;
            }
            case ']' -> enterStringControl(TerminalStringControlKind.OSC, State.OSC);
            case 'P' -> enterStringControl(TerminalStringControlKind.DCS, State.DCS);
            case '_' -> enterStringControl(TerminalStringControlKind.APC, State.APC);
            case '^' -> enterStringControl(TerminalStringControlKind.PM, State.PM);
            case 'D' -> {
                emitOperation(TerminalOperation.control("index"));
                screen.lineFeed();
            }
            case 'E' -> {
                emitOperation(TerminalOperation.control("next-line"));
                screen.lineFeed();
                screen.carriageReturn();
            }
            case 'H' -> {
                emitOperation(TerminalOperation.control("set-tab-stop"));
                screen.setTabStop();
            }
            case 'M' -> {
                emitOperation(TerminalOperation.control("reverse-index"));
                screen.reverseIndex();
            }
            case '7' -> {
                emitOperation(TerminalOperation.simple(TerminalOperationType.SAVE_CURSOR));
                screen.saveCursor();
            }
            case '8' -> {
                emitOperation(TerminalOperation.simple(TerminalOperationType.RESTORE_CURSOR));
                screen.restoreCursor();
            }
            case '=' -> {
                emitOperation(TerminalOperation.mode("application-keypad", true));
                screen.setApplicationKeypad(true);
            }
            case '>' -> {
                emitOperation(TerminalOperation.mode("application-keypad", false));
                screen.setApplicationKeypad(false);
            }
            case 'c' -> {
                emitOperation(TerminalOperation.control("full-reset"));
                screen.reset();
                emitSemanticEvent(TerminalSemanticEvent.terminalModeChanged("full-reset", true));
            }
            case 'Z' -> reply(PRIMARY_DEVICE_ATTRIBUTES);
            case 'n' -> screen.invokeCharset(2);
            case 'o' -> screen.invokeCharset(3);
            default -> log.trace("Terminal parser ignored escape final={}", (char) value);
        }
    }

    /**
     * Processes the final byte of an escape sequence with intermediates, such as
     * charset designations ({@code ESC ( 0}) and DECALN ({@code ESC # 8}).
     */
    private void acceptEscapeIntermediateByte(int value) {
        if (value == 0x1B) {
            enterEscape();
            return;
        }
        if (value == 0x18 || value == 0x1A) {
            intermediates.setLength(0);
            state = State.GROUND;
            return;
        }
        if (value < 0x20) {
            acceptControl(value);
            return;
        }
        if (value <= 0x2F) {
            escapeIgnored |= !appendIntermediate(value);
            return;
        }
        if (value > 0x7E) {
            return;
        }
        state = State.GROUND;
        if (escapeIgnored) {
            intermediates.setLength(0);
            return;
        }
        final char intermediate = intermediates.charAt(0);
        switch (intermediate) {
            case '(' -> designateCharset(0, value);
            case ')', '-' -> designateCharset(1, value);
            case '*', '.' -> designateCharset(2, value);
            case '+', '/' -> designateCharset(3, value);
            case '#' -> {
                if (value == '8') {
                    emitOperation(TerminalOperation.control("screen-alignment"));
                    screen.fillWithAlignmentPattern();
                }
            }
            default -> log.trace("Terminal parser ignored escape intermediate={} final={}", intermediate, (char) value);
        }
        intermediates.setLength(0);
    }

    private void designateCharset(int slot, int finalByte) {
        final TerminalCharset charset = TerminalCharset.fromDesignator(finalByte);
        emitOperation(new TerminalOperation(TerminalOperationType.CONTROL, Map.of(
                "name", "designate-charset",
                "slot", Integer.toString(slot),
                "charset", charset.name())));
        screen.designateCharset(slot, charset);
    }

    /**
     * Accumulates CSI prefix, parameter, and intermediate bytes until a final
     * byte is reached, then dispatches the complete command.
     * Malformed sequences are consumed up to their final byte and ignored.
     */
    private void acceptCsiByte(int value) {
        if (value == 0x1B) {
            enterEscape();
            return;
        }
        if (value == 0x18 || value == 0x1A) {
            state = State.GROUND;
            return;
        }
        if (value < 0x20) {
            acceptControl(value);
            return;
        }
        if (value >= 0x3C && value <= 0x3F) {
            if (parameters.isEmpty() && intermediates.isEmpty() && csiPrefix == 0) {
                csiPrefix = (char) value;
            } else {
                csiIgnored = true;
            }
            return;
        }
        if (value >= 0x30 && value <= 0x3B) {
            if (!intermediates.isEmpty()) {
                csiIgnored = true;
            } else if (parameters.length() < MAX_CSI_PARAMETER_CHARACTERS) {
                parameters.append((char) value);
            } else {
                csiIgnored = true;
            }
            return;
        }
        if (value >= 0x20 && value <= 0x2F) {
            csiIgnored |= !appendIntermediate(value);
            return;
        }
        if (value >= 0x40 && value <= 0x7E) {
            state = State.GROUND;
            if (csiIgnored) {
                log.trace("Terminal parser ignored malformed CSI final={}", (char) value);
            } else {
                csiHandler.dispatchCsi((char) value, csiPrefix, parameters.toString(), intermediates.toString());
            }
            parameters.setLength(0);
            intermediates.setLength(0);
            return;
        }
        // DEL and bytes above 0x7E are ignored inside a control sequence.
    }

    private boolean appendIntermediate(int value) {
        if (intermediates.length() >= MAX_INTERMEDIATE_CHARACTERS) {
            return false;
        }
        intermediates.append((char) value);
        return true;
    }

    /**
     * Accepts the accept osc byte input and advances parser state.
     * BEL and ST ({@code ESC \}) terminate the payload; byte {@code 0x9C} is a
     * UTF-8 continuation byte and part of the payload.
     */
    private void acceptOscByte(int value) {
        if (value == 0x07) {
            stringControlTerminator = "\u0007";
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
            stringControlTerminator = "\u001B\\";
            finishStringControl();
        } else if (value == 0x18 || value == 0x1A) {
            cancelStringControl();
        } else {
            abortStringControlIntoEscape(value);
        }
    }

    /**
     * Accepts the accept string control byte input and advances parser state.
     */
    private void acceptStringControlByte(int value, State escapeState) {
        if (value == 0x18 || value == 0x1A) {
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
            stringControlTerminator = "\u001B\\";
            finishStringControl();
        } else if (value == 0x18 || value == 0x1A) {
            cancelStringControl();
        } else {
            abortStringControlIntoEscape(value);
        }
    }

    /**
     * Handles ESC followed by anything other than {@code \} inside a string
     * control: the string is abandoned and the ESC starts a new sequence.
     */
    private void abortStringControlIntoEscape(int value) {
        log.trace("Terminal parser aborted string control kind={} payloadBytes={}", stringControlKind, stringControlBytes);
        cancelStringControl();
        enterEscape();
        acceptEscapeByte(value);
    }

    /**
     * Coordinates the enter string control helper behavior for the surrounding workflow.
     */
    private void enterStringControl(TerminalStringControlKind kind, State stringState) {
        stringControlKind = kind;
        stringControlBytes = 0;
        stringControlLimitExceeded = false;
        stringControlTerminator = "\u001B\\";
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
        if (!oscHandler.dispatch(payload, stringControlBytes)) {
            log.debug("Terminal parser ignored unsupported OSC payload command={} payloadBytes={}", oscCommand(payload), stringControlBytes);
            semanticEventListener.onTerminalSemanticEvent(
                    TerminalSemanticEvent.unsupportedStringControl(stringControlKind, stringControlBytes));
        }
    }

    /**
     * Writes the complete UTF-8 prefix of the buffered printable bytes to the
     * screen and keeps an incomplete trailing code point for the next chunk.
     */
    private void flushPrintableBytesWhenComplete() {
        final int size = printableBytes.size();
        if (size == 0) {
            return;
        }
        byte[] bytes = printableBytes.toByteArray();
        int complete = completePrefixLength(bytes);
        if (complete == 0) {
            return;
        }
        printableBytes.reset();
        if (complete < size) {
            printableBytes.write(bytes, complete, size - complete);
        }
        printText(new String(bytes, 0, complete, StandardCharsets.UTF_8));
    }

    /**
     * Returns the length of the longest prefix that does not end inside a
     * multibyte UTF-8 sequence.
     */
    private static int completePrefixLength(byte[] bytes) {
        int index = bytes.length;
        int scanned = 0;
        while (index > 0 && scanned < 4) {
            index--;
            scanned++;
            final int value = bytes[index] & 0xFF;
            if ((value & 0b1100_0000) != 0b1000_0000) {
                final int expected = (value & 0b1000_0000) == 0 ? 1
                        : (value & 0b1110_0000) == 0b1100_0000 ? 2
                        : (value & 0b1111_0000) == 0b1110_0000 ? 3
                        : (value & 0b1111_1000) == 0b1111_0000 ? 4
                        : 1;
                return scanned >= expected ? bytes.length : index;
            }
        }
        return bytes.length;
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
        printText(new String(bytes, StandardCharsets.UTF_8));
    }

    private void printText(String text) {
        emitOperation(TerminalOperation.printText(text));
        for (int index = 0; index < text.length(); ) {
            final int codePoint = text.codePointAt(index);
            index += Character.charCount(codePoint);
            if (!Character.isISOControl(codePoint)) {
                screen.putCodePoint(codePoint);
            }
        }
    }

    private void emitOperation(TerminalOperation operation) {
        operationListener.onTerminalOperation(operation);
    }

    private void reply(String sequence) {
        log.trace("Terminal parser host reply bytes={}", sequence.length());
        hostResponder.reply(sequence.getBytes(StandardCharsets.UTF_8));
    }

    private void emitSemanticEvent(TerminalSemanticEvent event) {
        log.trace("Terminal semantic event emitted type={} payloadBytes={}", event.type(), event.payloadBytes());
        semanticEventListener.onTerminalSemanticEvent(event);
    }

    /**
     * Enumerates state values used by terminal core behavior.
     */
    private enum State {
        GROUND,
        ESCAPE,
        ESCAPE_INTERMEDIATE,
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
