package cz.auderis.audatty.ssh.probe;

import cz.auderis.audatty.ssh.SshConnectionParameters;

import java.io.IOException;

public interface SshProbeExecutor {

    SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition) throws IOException;

}
