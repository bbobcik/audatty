package cz.auderis.audatty.ssh.probe;

import cz.auderis.audatty.ssh.SshConnectionParameters;

import java.io.IOException;

/**
 * Defines the contract for ssh probe executor integrations in SSH probe code.
 */

public interface SshProbeExecutor {

    SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition) throws IOException;

    default SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition,
                                   java.util.function.BooleanSupplier permitted) throws IOException {
        if (!permitted.getAsBoolean()) {
            throw new java.io.InterruptedIOException("Probe authorization is no longer current");
        }
        return execute(parameters, definition);
    }

    /** Executes a catalog probe using an exact, previously reviewed host-key pin. */
    default SshProbeResult executePinned(SshConnectionParameters parameters, SshProbeDefinition definition,
                                        String hostFingerprint, java.util.function.BooleanSupplier permitted) throws IOException {
        throw new IOException("Pinned probes are unavailable");
    }

}
