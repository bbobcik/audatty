package cz.auderis.audatty.ssh;

import cz.auderis.audatty.terminal.core.TerminalSize;

import java.io.Closeable;
import java.io.IOException;

public interface SshShellSession extends Closeable {

    SshConnectionState state();

    void write(byte[] bytes) throws IOException;

    void resize(TerminalSize size) throws IOException;
}
