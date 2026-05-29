package cz.auderis.audatty.ssh;

import cz.auderis.audatty.terminal.core.TerminalSize;

import java.io.IOException;

public interface SshShellSessionConnector {

    default SshTerminalIdentity terminalIdentity() {
        return SshTerminalIdentity.conservativeDefault();
    }

    SshShellSession connect(
            SshConnectionParameters parameters,
            TerminalSize initialSize,
            SshShellSessionListener listener
    ) throws IOException;
}
