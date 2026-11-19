package cz.auderis.audatty.ssh;

import cz.auderis.audatty.terminal.core.TerminalSize;

import java.io.Closeable;
import java.io.IOException;
import java.util.Optional;

/**
 * Defines the contract for ssh shell session integrations in SSH transport code.
 */

public interface SshShellSession extends Closeable {

    SshConnectionState state();

    /** Verification evidence for this attempt when the underlying transport exposes it. */
    default Optional<SshConnectionBinding> connectionBinding() {
        return Optional.empty();
    }

    default Optional<SshProtocolDetails> protocolDetails() {
        return Optional.empty();
    }

    default SshTmuxTimeout.Response tmuxTimeout(SshTmuxTimeout.Request request) throws IOException {
        return SshTmuxTimeout.Response.unavailable();
    }

    default SshSudoCompanion openSudoCompanion(SshSudoCompanion.Activation activation) throws IOException {
        throw new IOException("Desktop sudo is unavailable for this connection");
    }

    void write(byte[] bytes) throws IOException;

    void resize(TerminalSize size) throws IOException;

    /** Releases transport resources and waits for the output producer to stop. */
    @Override
    void close() throws IOException;
}
