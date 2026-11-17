package cz.auderis.audatty.terminal.core;

import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
    private static final int MAX_TITLE_CHARACTERS = 512;

    private final TerminalScreen screen;
    private final TerminalParserOptions options;
    private final TerminalSemanticEventListener semanticEventListener;
    private final TerminalOperationListener operationListener;
    private final TerminalHostResponder hostResponder;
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
                dispatchCsi((char) value, csiPrefix, parameters.toString(), intermediates.toString());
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
        return switch (command) {
            case "0" -> dispatchTitle("both", value);
            case "1" -> dispatchTitle("icon", value);
            case "2" -> dispatchTitle("window", value);
            case "7" -> dispatchOsc7(value);
            case "8" -> {
                dispatchOsc8(value);
                yield true;
            }
            case "10", "11", "12" -> dispatchDynamicColor(Integer.parseInt(command), value);
            case "52" -> {
                dispatchOsc52(value);
                yield true;
            }
            case "133" -> {
                dispatchOsc133(value);
                yield true;
            }
            case "99" -> {
                dispatchNotification(value);
                yield true;
            }
            case ShellTimeoutSignal.OSC -> {
                var event = ShellTimeoutSignal.parse(value, stringControlBytes);
                if (event != null) semanticEventListener.onTerminalSemanticEvent(event);
                yield true;
            }
            default -> false;
        };
    }

    private void dispatchNotification(String value) {
        int separator = value.indexOf(';');
        if (separator < 0 || separator == value.length() - 1 || stringControlBytes > 2304) return;
        String metadata = value.substring(0, separator);
        if (!metadata.isEmpty()) {
            for (String field : metadata.split(":", -1)) {
                if (field.length() < 3 || !Character.isLetter(field.charAt(0)) || field.charAt(1) != '=') return;
                if (field.charAt(0) == 'p' && !field.equals("p=title")) return;
                if (field.charAt(0) == 'd' && !field.equals("d=1")) return;
                if (field.charAt(0) == 'e' && !field.equals("e=0")) return;
            }
        }
        semanticEventListener.onTerminalSemanticEvent(new TerminalSemanticEvent(
                TerminalSemanticEventType.NOTIFICATION_REQUEST, TerminalStringControlKind.OSC,
                stringControlBytes, "Terminal notification requested"));
    }

    /** Surfaces a bounded OSC 0/1/2 title with control characters removed. */
    private boolean dispatchTitle(String target, String value) {
        StringBuilder title = new StringBuilder(Math.min(value.length(), MAX_TITLE_CHARACTERS));
        value.codePoints()
             .filter(codePoint -> !Character.isISOControl(codePoint))
             .limit(MAX_TITLE_CHARACTERS)
             .forEach(title::appendCodePoint);
        emitSemanticEvent(TerminalSemanticEvent.titleChanged(stringControlBytes, target, title.toString()));
        return true;
    }

    /**
     * Answers OSC 10/11/12 color queries ({@code ?}); color assignments are
     * accepted and ignored.
     */
    private boolean dispatchDynamicColor(int code, String value) {
        if (!"?".equals(value)) {
            return true;
        }
        Optional<TerminalColor.Rgb> color = hostResponder.dynamicColor(code);
        color.ifPresent(rgb -> reply("\u001B]" + code + ";rgb:"
                + hex16(rgb.red()) + '/' + hex16(rgb.green()) + '/' + hex16(rgb.blue())
                + stringControlTerminator));
        return true;
    }

    private static String hex16(int component) {
        String hex = String.format("%02x", component & 0xFF);
        return hex + hex;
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
        String id = hyperlinkId(parameters);
        screen.setActiveHyperlink(uri.isBlank() ? null : new TerminalCell.Hyperlink(uri, id));
        semanticEventListener.onTerminalSemanticEvent(
                TerminalSemanticEvent.hyperlink(
                        stringControlBytes,
                        uri,
                        id,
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
        if (delimiter < 0) {
            return;
        }
        StringBuilder selection = new StringBuilder();
        for (int index = 0; index < delimiter; index++) {
            char selector = value.charAt(index);
            if ("cps01234567".indexOf(selector) < 0) {
                return;
            }
            if (selection.indexOf(String.valueOf(selector)) < 0) {
                selection.append(selector);
            }
        }
        String encodedPayload = value.substring(delimiter + 1);
        semanticEventListener.onTerminalSemanticEvent(
                TerminalSemanticEvent.clipboardRequest(stringControlBytes, selection.toString(), encodedPayload.length(), encodedPayload));
    }

    /**
     * Coordinates the dispatch osc133 helper behavior for the surrounding workflow.
     */
    private void dispatchOsc133(String value) {
        int delimiter = value.indexOf(';');
        String marker = delimiter < 0 ? value : value.substring(0, delimiter);
        String exitStatus = "D".equals(marker) && delimiter >= 0 ? osc133ExitStatus(value, delimiter + 1) : "";
        semanticEventListener.onTerminalSemanticEvent(
                TerminalSemanticEvent.shellIntegrationMarker(stringControlBytes, marker, exitStatus,
                        screen.alternateScreen() ? Map.of() : Map.of(
                                "screenEpoch", Long.toString(screen.captureEpoch()),
                                "line", Long.toString(screen.scrolledLineCount() + screen.cursor().row()),
                                "column", Integer.toString(screen.insertionColumn()))));
    }

    private String osc133ExitStatus(String value, int start) {
        int delimiter = value.indexOf(';', start);
        int end = delimiter < 0 ? value.length() : delimiter;
        if (start == end) return "";
        try {
            return Integer.toString(Integer.parseInt(value, start, end, 10));
        } catch (NumberFormatException exception) {
            log.debug("Ignoring invalid OSC 133 command exit status");
            return "";
        }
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
    private void dispatchCsi(char finalByte, char prefix, String rawParameters, String intermediate) {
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

    private void reply(String sequence) {
        log.trace("Terminal parser host reply bytes={}", sequence.length());
        hostResponder.reply(sequence.getBytes(StandardCharsets.UTF_8));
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

    /**
     * Applies SGR parameters to the current text style.
     * <p>
     * The implementation supports reset, text attributes (bold, faint, italic,
     * underline styles, blink, inverse, conceal, strikethrough, overline), ANSI
     * and bright colors, and 256-color and 24-bit colors in both the
     * semicolon form ({@code 38;2;r;g;b}) and the ITU T.416 colon form
     * ({@code 38:2::r:g:b}).
     * Unknown style codes are ignored so a later supported code in the same
     * sequence can still take effect.
     */
    private void applySgr(List<int[]> parsed) {
        List<int[]> codes = parsed.isEmpty() ? List.<int[]>of(new int[] { 0 }) : parsed;
        TerminalTextStyle style = screen.currentStyle();
        for (int index = 0; index < codes.size(); index++) {
            final int[] parameter = codes.get(index);
            final int code = Math.max(0, parameter[0]);
            switch (code) {
                case 0 -> style = TerminalTextStyle.defaults();
                case 1 -> style = style.withBold(true);
                case 2 -> style = style.withFaint(true);
                case 3 -> style = style.withItalic(true);
                case 4 -> style = style.withUnderlineStyle(parameter.length > 1 ? underlineStyle(parameter[1]) : TerminalUnderlineStyle.SINGLE);
                case 5, 6 -> style = style.withBlink(true);
                case 7 -> style = style.withInverse(true);
                case 8 -> style = style.withInvisible(true);
                case 9 -> style = style.withStrikethrough(true);
                case 21 -> style = style.withUnderlineStyle(TerminalUnderlineStyle.DOUBLE);
                case 22 -> style = style.withBold(false)
                                        .withFaint(false);
                case 23 -> style = style.withItalic(false);
                case 24 -> style = style.withUnderlineStyle(TerminalUnderlineStyle.NONE);
                case 25 -> style = style.withBlink(false);
                case 27 -> style = style.withInverse(false);
                case 28 -> style = style.withInvisible(false);
                case 29 -> style = style.withStrikethrough(false);
                case 39 -> style = style.withForeground(TerminalColor.defaults());
                case 49 -> style = style.withBackground(TerminalColor.defaults());
                case 53 -> style = style.withOverline(true);
                case 55 -> style = style.withOverline(false);
                case 38, 48, 58 -> {
                    ExtendedColor extended = extendedColor(codes, index);
                    index = extended.lastIndex();
                    if (extended.color() != null) {
                        if (code == 38) {
                            style = style.withForeground(extended.color());
                        } else if (code == 48) {
                            style = style.withBackground(extended.color());
                        }
                    }
                }
                default -> {
                    if (code >= 30 && code <= 37) {
                        style = style.withForeground(TerminalColor.indexed(code - 30));
                    } else if (code >= 40 && code <= 47) {
                        style = style.withBackground(TerminalColor.indexed(code - 40));
                    } else if (code >= 90 && code <= 97) {
                        style = style.withForeground(TerminalColor.indexed(code - 90 + 8));
                    } else if (code >= 100 && code <= 107) {
                        style = style.withBackground(TerminalColor.indexed(code - 100 + 8));
                    }
                }
            }
        }
        emitOperation(TerminalOperation.style(style));
        screen.setCurrentStyle(style);
    }

    private static TerminalUnderlineStyle underlineStyle(int value) {
        return switch (value) {
            case 0 -> TerminalUnderlineStyle.NONE;
            case 2 -> TerminalUnderlineStyle.DOUBLE;
            case 3 -> TerminalUnderlineStyle.CURLY;
            case 4 -> TerminalUnderlineStyle.DOTTED;
            case 5 -> TerminalUnderlineStyle.DASHED;
            default -> TerminalUnderlineStyle.SINGLE;
        };
    }

    /**
     * Decodes an extended color starting at {@code index}.
     * The colon form keeps all arguments inside one parameter; the semicolon
     * form consumes the following parameters.
     */
    private static ExtendedColor extendedColor(List<int[]> codes, int index) {
        final int[] parameter = codes.get(index);
        if (parameter.length > 1) {
            final int kind = parameter[1];
            if (kind == 5 && parameter.length > 2) {
                return new ExtendedColor(indexedColor(parameter[2]), index);
            }
            if (kind == 2) {
                // 38:2:<colorspace>:r:g:b, tolerating the common 38:2:r:g:b variant.
                final int offset = parameter.length >= 6 ? 3 : 2;
                if (parameter.length >= offset + 3) {
                    return new ExtendedColor(rgbColor(parameter[offset], parameter[offset + 1], parameter[offset + 2]), index);
                }
            }
            return new ExtendedColor(null, index);
        }
        if (index + 1 >= codes.size()) {
            return new ExtendedColor(null, index);
        }
        final int kind = codes.get(index + 1)[0];
        if (kind == 5 && index + 2 < codes.size()) {
            return new ExtendedColor(indexedColor(codes.get(index + 2)[0]), index + 2);
        }
        if (kind == 2 && index + 4 < codes.size()) {
            return new ExtendedColor(rgbColor(codes.get(index + 2)[0], codes.get(index + 3)[0], codes.get(index + 4)[0]), index + 4);
        }
        return new ExtendedColor(null, codes.size() - 1);
    }

    private static TerminalColor indexedColor(int value) {
        return value < 0 || value > 255 ? null : TerminalColor.indexed(value);
    }

    private static TerminalColor rgbColor(int red, int green, int blue) {
        return TerminalColor.rgb(Math.clamp(red, 0, 255), Math.clamp(green, 0, 255), Math.clamp(blue, 0, 255));
    }

    private record ExtendedColor(TerminalColor color, int lastIndex) {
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
