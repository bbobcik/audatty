package cz.auderis.audatty.terminal.core;

import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Applies completed OSC commands after the stream parser has enforced its bounds. */
@Slf4j
final class TerminalOscHandler {
    private static final int MAX_TITLE_CHARACTERS = 512;
    private final TerminalScreen screen;
    private final TerminalSemanticEventListener semanticEventListener;
    private final TerminalHostResponder hostResponder;
    private final Consumer<TerminalSemanticEvent> emitSemanticEvent;
    private final Consumer<String> reply;
    private final Supplier<String> terminator;

    TerminalOscHandler(TerminalScreen screen, TerminalSemanticEventListener semanticEventListener,
                       TerminalHostResponder hostResponder, Consumer<TerminalSemanticEvent> emitSemanticEvent,
                       Consumer<String> reply, Supplier<String> terminator) {
        this.screen = screen;
        this.semanticEventListener = semanticEventListener;
        this.hostResponder = hostResponder;
        this.emitSemanticEvent = emitSemanticEvent;
        this.reply = reply;
        this.terminator = terminator;
    }

    /**
     * Returns whether dispatch osc payload is true for the current state.
     */
    boolean dispatch(String payload, int payloadBytes) {
        int delimiter = payload.indexOf(';');
        if (delimiter < 0) {
            return false;
        }
        String command = payload.substring(0, delimiter);
        String value = payload.substring(delimiter + 1);
        return switch (command) {
            case "0" -> dispatchTitle("both", value, payloadBytes);
            case "1" -> dispatchTitle("icon", value, payloadBytes);
            case "2" -> dispatchTitle("window", value, payloadBytes);
            case "7" -> dispatchOsc7(value, payloadBytes);
            case "8" -> {
                dispatchOsc8(value, payloadBytes);
                yield true;
            }
            case "10", "11", "12" -> dispatchDynamicColor(Integer.parseInt(command), value);
            case "52" -> {
                dispatchOsc52(value, payloadBytes);
                yield true;
            }
            case "133" -> {
                dispatchOsc133(value, payloadBytes);
                yield true;
            }
            case "99" -> {
                dispatchNotification(value, payloadBytes);
                yield true;
            }
            case ShellTimeoutSignal.OSC -> {
                var event = ShellTimeoutSignal.parse(value, payloadBytes);
                if (event != null) semanticEventListener.onTerminalSemanticEvent(event);
                yield true;
            }
            case SnippetInstallSignal.OSC -> {
                var report = SnippetInstallSignal.parse(value, payloadBytes);
                if (report != null) semanticEventListener.onSnippetInstallSignal(report);
                yield true;
            }
            case SudoAskpassSignal.OSC -> {
                var signal = SudoAskpassSignal.parse(value, payloadBytes);
                if (signal != null) semanticEventListener.onSudoAskpassSignal(signal);
                yield true;
            }
            default -> false;
        };
    }

    private void dispatchNotification(String value, int payloadBytes) {
        int separator = value.indexOf(';');
        if (separator < 0 || separator == value.length() - 1 || payloadBytes > 2304) return;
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
                payloadBytes, "Terminal notification requested"));
    }

    /** Surfaces a bounded OSC 0/1/2 title with control characters removed. */
    private boolean dispatchTitle(String target, String value, int payloadBytes) {
        StringBuilder title = new StringBuilder(Math.min(value.length(), MAX_TITLE_CHARACTERS));
        value.codePoints()
             .filter(codePoint -> !Character.isISOControl(codePoint))
             .limit(MAX_TITLE_CHARACTERS)
             .forEach(title::appendCodePoint);
        emitSemanticEvent.accept(TerminalSemanticEvent.titleChanged(payloadBytes, target, title.toString()));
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
        color.ifPresent(rgb -> reply.accept("\u001B]" + code + ";rgb:"
                + hex16(rgb.red()) + '/' + hex16(rgb.green()) + '/' + hex16(rgb.blue())
                + terminator.get()));
        return true;
    }

    private static String hex16(int component) {
        String hex = String.format("%02x", component & 0xFF);
        return hex + hex;
    }

    /**
     * Returns whether dispatch osc7 is true for the current state.
     */
    private boolean dispatchOsc7(String value, int payloadBytes) {
        try {
            URI uri = new URI(value);
            if (!"file".equalsIgnoreCase(uri.getScheme())) {
                return false;
            }
            semanticEventListener.onTerminalSemanticEvent(
                    TerminalSemanticEvent.currentDirectory(
                            payloadBytes,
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
    private void dispatchOsc8(String value, int payloadBytes) {
        int delimiter = value.indexOf(';');
        String parameters = delimiter < 0 ? value : value.substring(0, delimiter);
        String uri = delimiter < 0 ? "" : value.substring(delimiter + 1);
        String id = hyperlinkId(parameters);
        screen.setActiveHyperlink(uri.isBlank() ? null : new TerminalCell.Hyperlink(uri, id));
        semanticEventListener.onTerminalSemanticEvent(
                TerminalSemanticEvent.hyperlink(
                        payloadBytes,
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
    private void dispatchOsc52(String value, int payloadBytes) {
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
                TerminalSemanticEvent.clipboardRequest(payloadBytes, selection.toString(), encodedPayload.length(), encodedPayload));
    }

    /**
     * Coordinates the dispatch osc133 helper behavior for the surrounding workflow.
     */
    private void dispatchOsc133(String value, int payloadBytes) {
        int delimiter = value.indexOf(';');
        String marker = delimiter < 0 ? value : value.substring(0, delimiter);
        String exitStatus = "D".equals(marker) && delimiter >= 0 ? osc133ExitStatus(value, delimiter + 1) : "";
        semanticEventListener.onTerminalSemanticEvent(
                TerminalSemanticEvent.shellIntegrationMarker(payloadBytes, marker, exitStatus,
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

}
