package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.diagnostics.RawCommunicationPacketKind;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel;
import cz.auderis.audatty.app.semantic.SessionLocalActivityType;
import cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition;
import cz.auderis.audatty.terminal.swing.TerminalInputSource;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import lombok.extern.slf4j.Slf4j;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Mediates terminal input and its final attempt-scoped write gate. */
@Slf4j
final class SessionInputDispatch {
    private final TerminalPanel terminalPanel;
    private final DefaultSessionSemanticModel semanticModel;
    private final SessionCommandTracking commands;
    private final SessionCommunicationCapture communication;
    private final LongSupplier monotonicNanos;
    private final SessionAttentionWatch attentionWatch;
    private final Supplier<SessionConnectionAttempt> currentAttempt;
    private final Supplier<BooleanSupplier> captureInputTarget;
    private final Function<Supplier<Boolean>, Boolean> runWithCurrentAttempt;
    private final BooleanSupplier holdActive;
    private final Runnable acknowledgeShellTimeout;
    private final Runnable promptChanged;
    private final Runnable sensitiveInputAccepted;
    private final Consumer<UserDiagnostic> reportDiagnostic;

    SessionInputDispatch(TerminalPanel terminalPanel, DefaultSessionSemanticModel semanticModel,
                         SessionCommandTracking commands, SessionCommunicationCapture communication,
                         LongSupplier monotonicNanos, SessionAttentionWatch attentionWatch,
                         Supplier<SessionConnectionAttempt> currentAttempt, Supplier<BooleanSupplier> captureInputTarget,
                         Function<Supplier<Boolean>, Boolean> runWithCurrentAttempt, BooleanSupplier holdActive,
                         Runnable acknowledgeShellTimeout, Runnable promptChanged, Runnable sensitiveInputAccepted,
                         Consumer<UserDiagnostic> reportDiagnostic) {
        this.terminalPanel = terminalPanel;
        this.semanticModel = semanticModel;
        this.commands = commands;
        this.communication = communication;
        this.monotonicNanos = monotonicNanos;
        this.attentionWatch = attentionWatch;
        this.currentAttempt = currentAttempt;
        this.captureInputTarget = captureInputTarget;
        this.runWithCurrentAttempt = runWithCurrentAttempt;
        this.holdActive = holdActive;
        this.acknowledgeShellTimeout = acknowledgeShellTimeout;
        this.promptChanged = promptChanged;
        this.sensitiveInputAccepted = sensitiveInputAccepted;
        this.reportDiagnostic = reportDiagnostic;
    }

    private boolean withCurrentAttempt(Supplier<Boolean> work) {
        return runWithCurrentAttempt.apply(work);
    }

    boolean replayInputSequenceOnEdt(String text, boolean enter, BooleanSupplier current) {
        boolean emitted = terminalPanel.emitPasteText(text, enter, current, bytes -> writeUserInput(TerminalInputSource.OTHER, bytes));
        if (emitted) {
            Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put("characters", Integer.toString(text.length()));
            attributes.put("lines", Integer.toString(lineCount(text)));
            semanticModel.recordLocalActivity(SessionLocalActivityType.INPUT_SEQUENCE_REPLAY, "input-sequence", attributes);
        }
        return emitted;
    }

    boolean submitSnippetTextOnEdt(String text, boolean enter, BooleanSupplier current) {
        return terminalPanel.emitInspectedEditorText(text, enter, current,
                bytes -> writeUserInput(TerminalInputSource.OTHER, bytes, current));
    }

    /**
     * Coordinates the line count helper behavior for the surrounding workflow.
     */
    private int lineCount(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int lines = 1;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character == '\r') {
                lines++;
                if (index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                    index++;
                }
            } else if (character == '\n') {
                lines++;
            }
        }
        return lines;
    }

    boolean queueMcpCommand(String text, String operationId, BooleanSupplier permitted,
                                    CommandReceipt receipt, Consumer<Boolean> completed) {
        return withCurrentAttempt(() -> terminalPanel.emitPasteText(text, true, permitted,
                PrintableCommand::isValid, bytes -> {
            return commands.enqueue(bytes, operationId, permitted, receipt, completed,
                    (data, guard, entering, written) -> writeInputWithDisposition(data, true,
                            RawCommunicationPacketKind.OUTGOING_OTHER, guard, entering, written));
        }));
    }

    boolean sendSensitiveTextOnEdt(char[] text, boolean enter, BooleanSupplier permittedOnWriter,
                                           Consumer<Boolean> completed) {
        if (text == null || text.length == 0) {
            return false;
        }
        byte[] bytes = encodeSensitiveText(text, enter);
        var attempt = captureInputTarget.get();
        try {
            boolean emitted = writeInput(bytes, false, RawCommunicationPacketKind.OUTGOING_SENSITIVE,
                    () -> attempt.getAsBoolean() && permittedOnWriter.getAsBoolean(), completed);
            if (emitted) {
                communication.markSensitive(currentAttempt.get());
                sensitiveInputAccepted.run();
                Map<String, String> attributes = new LinkedHashMap<>();
                attributes.put("characters", Integer.toString(text.length));
                attributes.put("lines", Integer.toString(lineCount(text)));
                attributes.put("encodedBytes", Integer.toString(bytes.length));
                semanticModel.recordLocalActivity(SessionLocalActivityType.SENSITIVE_INPUT, "sensitive-input", attributes);
            }
            return emitted;
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    /**
     * Coordinates the encode sensitive text helper behavior for the surrounding workflow.
     */
    private byte[] encodeSensitiveText(char[] text, boolean enter) {
        ByteBuffer byteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(text));
        int textLength = byteBuffer.remaining();
        byte[] bytes = new byte[textLength + (enter ? 1 : 0)];
        try {
            byteBuffer.get(bytes, 0, textLength);
            if (enter) bytes[textLength] = '\r';
        } finally {
            if (byteBuffer.hasArray()) {
                Arrays.fill(byteBuffer.array(), (byte) 0);
            }
        }
        return bytes;
    }

    /**
     * Writes the write input data to the current target.
     */
    private boolean writeInput(byte[] bytes, boolean commandEditingCandidate, RawCommunicationPacketKind packetKind) {
        return writeInput(bytes, commandEditingCandidate, packetKind, () -> true);
    }

    private boolean writeInput(byte[] bytes, boolean commandEditingCandidate, RawCommunicationPacketKind packetKind,
                               BooleanSupplier permitted) {
        return writeInput(bytes, commandEditingCandidate, packetKind, permitted, ignored -> {});
    }

    private boolean writeInput(byte[] bytes, boolean commandEditingCandidate, RawCommunicationPacketKind packetKind,
                               BooleanSupplier permitted, Consumer<Boolean> completed) {
        return writeInputWithDisposition(bytes, commandEditingCandidate, packetKind, permitted, () -> {},
                disposition -> completed.accept(disposition == WriteDisposition.SENT));
    }

    private boolean writeInputWithDisposition(byte[] bytes, boolean commandEditingCandidate,
                                              RawCommunicationPacketKind packetKind, BooleanSupplier permitted,
                                              Runnable entering,
                                              Consumer<WriteDisposition> completed) {
        SessionConnectionAttempt attempt = currentAttempt.get();
        if (attempt == null || attempt.handle == null || attempt.terminalSignalled() || attempt.timeoutProtection.holding()) {
            return false;
        }
        boolean operatorInput = packetKind == RawCommunicationPacketKind.OUTGOING_KEYBOARD
                || packetKind == RawCommunicationPacketKind.OUTGOING_MOUSE;
        if (!attempt.input.writeWithDisposition(attempt.handle, bytes, permitted, entering, completed, operatorInput)) {
            long now = monotonicNanos.getAsLong();
            if (!attempt.inputRejectionReported || now - attempt.inputRejectionReportedAt >= TimeUnit.SECONDS.toNanos(5)) {
                attempt.inputRejectionReported = true;
                attempt.inputRejectionReportedAt = now;
                String message = bytes.length > SessionInputWriter.MAX_PENDING_BYTES
                        ? "Terminal input exceeds the 1 MiB limit and was not queued."
                        : "Terminal input was not queued because the session is busy or closed.";
                reportDiagnostic.accept(new UserDiagnostic("Terminal input", message));
            }
            return false;
        }
        communication.outgoing(attempt, packetKind, bytes);
        semanticModel.recordBytesSent(bytes.length);
        if (commandEditingCandidate) {
            semanticModel.recordTerminalInput(bytes.length);
        }
        return true;
    }

    /**
     * Coordinates the line count helper behavior for the surrounding workflow.
     */
    private int lineCount(char[] text) {
        if (text == null || text.length == 0) {
            return 0;
        }
        int lines = 1;
        for (int index = 0; index < text.length; index++) {
            char character = text[index];
            if (character == '\r') {
                lines++;
                if (index + 1 < text.length && text[index + 1] == '\n') {
                    index++;
                }
            } else if (character == '\n') {
                lines++;
            }
        }
        return lines;
    }

    /**
     * {@inheritDoc}
     */
    boolean sendMcpText(String text, BooleanSupplier permitted) {
        return withCurrentAttempt(() -> {
            if (!permitted.getAsBoolean()) {
                return false;
            }
            invalidateMcpCommand();
            return sendMcpTextOnEdt(text, permitted);
        });
    }

    boolean sendMcpPaste(String text, BooleanSupplier permitted) {
        return withCurrentAttempt(() -> terminalPanel.emitPasteText(text, permitted,
                bytes -> {
                    invalidateMcpCommand();
                    return writeInput(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER, permitted);
                }));
    }

    boolean submitMcpCommand(String text, String operationId, BooleanSupplier permitted,
                                    CommandReceipt receipt) {
        boolean queued = queueMcpCommand(text, operationId, permitted, receipt, ignored -> {});
        if (!queued) receipt.written(WriteDisposition.NOT_SENT);
        return queued;
    }

    private boolean sendMcpTextOnEdt(String text, BooleanSupplier permitted) {
        if (text == null || text.isEmpty()) {
            log.debug("MCP terminal text input rejected because text is empty");
            return false;
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        boolean emitted = writeInput(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER, permitted);
        if (emitted) {
            Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put("characters", Integer.toString(text.length()));
            attributes.put("lines", Integer.toString(lineCount(text)));
            attributes.put("encodedBytes", Integer.toString(bytes.length));
            semanticModel.recordLocalActivity(SessionLocalActivityType.MCP_TERMINAL_INPUT, "mcp-text", attributes);
        }
        log.info("MCP terminal text input completed emitted={} characters={} bytes={}", emitted, text.length(), bytes.length);
        return emitted;
    }

    boolean sendMcpKeys(List<String> keyNames, BooleanSupplier permitted) {
        return withCurrentAttempt(() -> {
            if (!permitted.getAsBoolean()) {
                return false;
            }
            invalidateMcpCommand();
            return sendMcpKeysOnEdt(keyNames, permitted);
        });
    }

    private boolean sendMcpKeysOnEdt(List<String> keyNames, BooleanSupplier permitted) {
        if (keyNames == null || keyNames.isEmpty()) {
            log.debug("MCP terminal key input rejected because no keys were provided");
            return false;
        }
        byte[] bytes = encodeMcpKeys(keyNames);
        if (bytes.length == 0) {
            log.debug("MCP terminal key input rejected because no supported keys were provided keyCount={}", keyNames.size());
            return false;
        }
        boolean emitted = writeInput(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER, permitted);
        if (emitted) {
            Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put("keys", Integer.toString(keyNames.size()));
            attributes.put("encodedBytes", Integer.toString(bytes.length));
            semanticModel.recordLocalActivity(SessionLocalActivityType.MCP_TERMINAL_INPUT, "mcp-keys", attributes);
        }
        log.info("MCP terminal key input completed emitted={} keyCount={} bytes={}",
                emitted,
                keyNames.size(),
                bytes.length);
        return emitted;
    }

    private byte[] encodeMcpKeys(List<String> keyNames) {
        StringBuilder builder = new StringBuilder();
        for (String keyName : keyNames) {
            builder.append(encodedMcpKey(keyName));
        }
        return builder.toString()
                      .getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Coordinates the encoded mcp key helper behavior for the surrounding workflow.
     */
    private String encodedMcpKey(String keyName) {
        String rawKeyName = keyName == null ? "" : keyName.trim();
        String normalized = rawKeyName.toUpperCase(java.util.Locale.ROOT);
        if (normalized.startsWith("CTRL+") && normalized.length() == 6) {
            char key = normalized.charAt(5);
            if (key >= '@' && key <= '_') {
                return Character.toString((char) (key & 0x1F));
            }
        }
        if (normalized.startsWith("ALT+") && rawKeyName.length() == 5) {
            return "\u001B" + rawKeyName.charAt(4);
        }
        if (rawKeyName.length() == 1) {
            return rawKeyName;
        }
        return switch (normalized) {
            case "ENTER", "RETURN" -> "\r";
            case "TAB" -> "\t";
            case "ESC", "ESCAPE" -> "\u001B";
            case "BACKSPACE" -> "\u007F";
            case "UP", "ARROWUP" -> "\u001B[A";
            case "DOWN", "ARROWDOWN" -> "\u001B[B";
            case "RIGHT", "ARROWRIGHT" -> "\u001B[C";
            case "LEFT", "ARROWLEFT" -> "\u001B[D";
            case "HOME" -> "\u001B[H";
            case "END" -> "\u001B[F";
            case "PAGEUP", "PGUP" -> "\u001B[5~";
            case "PAGEDOWN", "PGDN" -> "\u001B[6~";
            case "DELETE", "DEL" -> "\u001B[3~";
            case "INSERT", "INS" -> "\u001B[2~";
            default -> "";
        };
    }

    boolean writeUserInput(TerminalInputSource source, byte[] bytes) {
        return writeUserInput(source, bytes, () -> true);
    }

    private boolean writeUserInput(TerminalInputSource source, byte[] bytes, BooleanSupplier permitted) {
        return withCurrentAttempt(() -> {
            if (holdActive.getAsBoolean() || !permitted.getAsBoolean()) return false;
            if (source != TerminalInputSource.TERMINAL_REPLY) {
                invalidateMcpCommand();
            }
            boolean accepted = writeInput(bytes, source != TerminalInputSource.TERMINAL_REPLY, packetKind(source), permitted);
            if (accepted && source == TerminalInputSource.KEYBOARD) {
                acknowledgeShellTimeout.run();
                attentionWatch.keyboardInput();
            }
            return accepted;
        });
    }

    private void invalidateMcpCommand() {
        promptChanged.run();
        commands.invalidateCommand();
    }

    private RawCommunicationPacketKind packetKind(TerminalInputSource source) {
        return switch (source) {
            case KEYBOARD -> RawCommunicationPacketKind.OUTGOING_KEYBOARD;
            case MOUSE -> RawCommunicationPacketKind.OUTGOING_MOUSE;
            case OTHER, TERMINAL_REPLY -> RawCommunicationPacketKind.OUTGOING_OTHER;
        };
    }

}
