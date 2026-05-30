package cz.auderis.audatty.ssh.probe;

import cz.auderis.audatty.ssh.SshConnectionParameters;

import java.io.IOException;

/**
 * Defines the contract for ssh probe executor integrations in SSH probe code.
 */

public interface SshProbeExecutor {

    SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition) throws IOException;

}
