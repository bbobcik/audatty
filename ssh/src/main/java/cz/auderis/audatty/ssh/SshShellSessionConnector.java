package cz.auderis.audatty.ssh;

import cz.auderis.audatty.terminal.core.TerminalSize;

import java.io.IOException;

/**
 * Defines the contract for ssh shell session connector integrations in SSH transport code.
 */

public interface SshShellSessionConnector {

    default SshTerminalIdentity terminalIdentity() {
        return SshTerminalIdentity.conservativeDefault();
    }

    /**
     * Opens a shell and transfers ownership of its handle to the caller.
     * Output may arrive before this call returns; deliver it from an independent producer so
     * backpressure cannot prevent handle delivery. Deliver EOF or failure after preceding output.
     * A caller may interrupt a pending connect; a failed connect must release the resources it acquired.
     *
     * @throws SshConnectCleanupException if releasing a failed connection also fails
     */
    SshShellSession connect(
            SshConnectionParameters parameters,
            TerminalSize initialSize,
            SshShellSessionListener listener
    ) throws IOException;

    /** Opens a shell using existing trust and credentials without requesting any user interaction. */
    default SshShellSession connectWithoutPrompts(SshConnectionParameters parameters, TerminalSize initialSize,
                                                 SshShellSessionListener listener) throws IOException {
        throw new IOException("This SSH connector requires user interaction. Open the connection manually.");
    }
}
