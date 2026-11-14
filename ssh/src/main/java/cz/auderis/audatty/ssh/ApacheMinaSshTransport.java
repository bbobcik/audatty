package cz.auderis.audatty.ssh;

import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.List;

/** Owns the client and authenticated session for one direct connection. */
record ApacheMinaSshTransport(SshClient client, ClientSession session, SshConnectionBinding binding,
                              List<AutoCloseable> parents) implements AutoCloseable {
    ApacheMinaSshTransport(SshClient client, ClientSession session, SshConnectionBinding binding) {
        this(client, session, binding, List.of());
    }

    @Override
    public void close() throws IOException {
        var resources = new java.util.ArrayList<AutoCloseable>();
        resources.add(session);
        resources.add(client::stop);
        resources.addAll(parents.reversed());
        release(resources.toArray(AutoCloseable[]::new));
    }

    static void releaseAfterFailure(Exception failure, AutoCloseable... resources) throws IOException {
        boolean interrupted = Thread.interrupted() || failure instanceof InterruptedIOException;
        try {
            release(resources);
        } catch (IOException cleanup) {
            throw new SshConnectCleanupException(failure, cleanup);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    static void release(AutoCloseable... resources) throws IOException {
        IOException failure = null;
        boolean interrupted = Thread.interrupted();
        try {
            for (var resource : resources) {
                if (resource != null) {
                    try {
                        resource.close();
                    } catch (Exception error) {
                        if (failure == null) {
                            failure = new IOException("Releasing SSH resources failed", error);
                        } else {
                            failure.addSuppressed(error);
                        }
                    } finally {
                        interrupted |= Thread.interrupted();
                    }
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
