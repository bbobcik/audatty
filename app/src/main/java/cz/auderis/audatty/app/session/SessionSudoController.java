package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.terminal.core.SudoAskpassSignal;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns the terminal-mediated sudo lifecycle without exposing remote text to diagnostics. */
@Slf4j
final class SessionSudoController {
    private final Supplier<SessionConnectionAttempt> current;
    private final SessionCommunicationCapture communication;
    private final Runnable markSensitive;
    private final Consumer<UserDiagnostic> diagnostic;
    private volatile Consumer<TerminalSessionCoordinator.SudoEvent> handler = ignored -> {};

    SessionSudoController(Supplier<SessionConnectionAttempt> current, SessionCommunicationCapture communication,
                          Runnable markSensitive, Consumer<UserDiagnostic> diagnostic) {
        this.current = current;
        this.communication = communication;
        this.markSensitive = markSensitive;
        this.diagnostic = diagnostic;
    }

    void handler(Consumer<TerminalSessionCoordinator.SudoEvent> value) { handler = value == null ? ignored -> {} : value; }

    void onSignal(SudoAskpassSignal signal) {
        var attempt = current.get();
        var priorId = attempt == null ? null : attempt.sudoRequest.identity();
        boolean dispatched = attempt != null && attempt.sudoRequest.dispatched();
        if (attempt == null || attempt.handle == null || attempt.terminalSignalled()
                || attempt.verifiedBinding.isEmpty() || !attempt.sudoRequest.accept(signal)) return;
        var requestId = signal.kind() == SudoAskpassSignal.Kind.CHALLENGE ? attempt.sudoRequest.identity() : priorId;
        switch (signal.kind()) {
            case CHALLENGE -> begin(attempt, signal.token(), requestId);
            case READY -> SwingUtilities.invokeLater(() -> {
                if (attempt == current.get() && attempt.sudoRequest.isCurrent(signal.token(), requestId))
                    handler.accept(new TerminalSessionCoordinator.SudoEvent(requestId, signal));
            });
            case RECEIPT, FINISHED -> {
                releaseInput(attempt);
                if (signal.kind() == SudoAskpassSignal.Kind.FINISHED && dispatched) reportUncertain(attempt, requestId);
                SwingUtilities.invokeLater(() -> handler.accept(new TerminalSessionCoordinator.SudoEvent(requestId, signal)));
            }
        }
    }

    private void begin(SessionConnectionAttempt attempt, String token, UUID requestId) {
        var release = attempt.input.restrictToSudo();
        if (release == null) { attempt.sudoRequest.close(); return; }
        attempt.sudoInputRelease = release;
        communication.end();
        communication.markSensitive(attempt);
        markSensitive.run();
        byte[] response = (token + "\n").getBytes(StandardCharsets.US_ASCII);
        attempt.input.writeSudo(attempt.handle, response,
                () -> attempt == current.get() && attempt.sudoRequest.isCurrent(token, requestId), ignored -> {});
        Arrays.fill(response, (byte) 0);
    }

    private void releaseInput(SessionConnectionAttempt attempt) {
        var release = attempt.sudoInputRelease;
        attempt.sudoInputRelease = null;
        if (release != null) release.run();
    }

    void dialogEnded(String token, UUID requestId) {
        var attempt = current.get();
        if (attempt != null && attempt.sudoRequest.isCurrent(token, requestId)) releaseInput(attempt);
    }

    boolean isCurrent(String token, UUID requestId) {
        var attempt = current.get();
        return attempt != null && !attempt.terminalSignalled() && attempt.sudoRequest.isCurrent(token, requestId);
    }

    void cancel(String token, UUID requestId) {
        var attempt = current.get();
        if (attempt == null || attempt.handle == null || !attempt.sudoRequest.isCurrent(token, requestId)) return;
        byte[] response = (token + ":-\n").getBytes(StandardCharsets.US_ASCII);
        attempt.input.writeSudo(attempt.handle, response,
                () -> attempt == current.get() && attempt.sudoRequest.isCurrent(token, requestId), ignored -> {});
        Arrays.fill(response, (byte) 0);
    }

    boolean send(String token, UUID requestId, char[] value) {
        var attempt = current.get();
        if (attempt == null || attempt.handle == null || !attempt.sudoRequest.isCurrent(token, requestId)) return false;
        ByteBuffer encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(value));
        byte[] secret = new byte[encoded.remaining()];
        byte[] frame = null;
        try {
            encoded.get(secret);
            if (secret.length == 0 || secret.length > 1024) return false;
            for (byte b : secret) if (b == 0 || b == '\n' || b == '\r') return false;
            byte[] content = Base64.getEncoder().encode(secret);
            byte[] prefix = (token + ":").getBytes(StandardCharsets.US_ASCII);
            frame = Arrays.copyOf(prefix, prefix.length + content.length + 1);
            System.arraycopy(content, 0, frame, prefix.length, content.length);
            frame[frame.length - 1] = '\n';
            Arrays.fill(content, (byte) 0);
            boolean queued = attempt.input.writeSudo(attempt.handle, frame,
                    () -> attempt == current.get() && attempt.sudoRequest.isCurrent(token, requestId),
                    () -> attempt.sudoRequest.markDispatched(requestId), disposition -> {
                        if (disposition == CommandReceipt.WriteDisposition.OUTCOME_UNKNOWN
                                || disposition == CommandReceipt.WriteDisposition.SENT && !attempt.sudoRequest.isCurrent(token, requestId))
                            SwingUtilities.invokeLater(() -> reportUncertain(attempt, requestId));
                    });
            if (queued) { communication.markSensitive(attempt); markSensitive.run(); }
            return queued;
        } finally {
            if (encoded.hasArray()) Arrays.fill(encoded.array(), (byte) 0);
            Arrays.fill(secret, (byte) 0);
            if (frame != null) Arrays.fill(frame, (byte) 0);
        }
    }

    private void reportUncertain(SessionConnectionAttempt attempt, UUID requestId) {
        if (!attempt.sudoRequest.reportUncertain(requestId)) return;
        String guidance = "Sudo response delivery is uncertain. Check the terminal before retrying.";
        log.warn("Desktop sudo reason=SUDO_DELIVERY_UNCERTAIN. {}", guidance);
        diagnostic.accept(UserDiagnostic.safe("Desktop sudo", guidance));
    }

    void retire(SessionConnectionAttempt attempt) {
        String token = attempt.sudoRequest.token();
        var requestId = attempt.sudoRequest.identity();
        if (token == null || requestId == null) return;
        if (attempt.sudoRequest.dispatched()) reportUncertain(attempt, requestId);
        attempt.sudoRequest.close();
        releaseInput(attempt);
        var signal = new SudoAskpassSignal(SudoAskpassSignal.Kind.FINISHED, token, "", "", "");
        Runnable notify = () -> handler.accept(new TerminalSessionCoordinator.SudoEvent(requestId, signal));
        if (SwingUtilities.isEventDispatchThread()) notify.run(); else SwingUtilities.invokeLater(notify);
    }
}
