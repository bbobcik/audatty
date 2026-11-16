package cz.auderis.audatty.ssh.devjob;

import cz.auderis.audatty.ssh.ApacheMinaSshConnectionSetup;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import org.apache.sshd.client.channel.ChannelExec;
import java.io.IOException;
import java.io.OutputStream;
import java.time.Duration;
import java.util.function.BooleanSupplier;

public final class SshDevJobConnector {
    private static final String LAUNCH = "/usr/bin/python3 -I /opt/audatty-dev/runner.py";
    private final ApacheMinaSshConnectionSetup setup;

    public SshDevJobConnector(ApacheMinaSshConnectionSetup setup) {
        this.setup = setup;
    }

    public Channel open(SshConnectionParameters parameters, String expectedHostFingerprint,
                        BooleanSupplier permitted) throws IOException {
        if (!permitted.getAsBoolean()) throw new IOException("Development job authorization expired");
        var lease = setup.openPinnedProbe(parameters, LAUNCH, expectedHostFingerprint, permitted);
        try {
            if (!permitted.getAsBoolean()) throw new IOException("Development job authorization expired");
            lease.channel().setErr(OutputStream.nullOutputStream());
            lease.channel().open().verify(Duration.ofSeconds(5));
            return new MinaChannel(lease);
        } catch (IOException | RuntimeException failure) {
            lease.close();
            throw failure;
        }
    }

    public interface Channel extends AutoCloseable {
        void send(SshDevJobProtocol.Request request) throws IOException;
        SshDevJobProtocol.Event read() throws IOException;
        @Override void close() throws IOException;
    }

    private static final class MinaChannel implements Channel {
        private final ApacheMinaSshConnectionSetup.ChannelLease<ChannelExec> lease;

        private MinaChannel(ApacheMinaSshConnectionSetup.ChannelLease<ChannelExec> lease) {
            this.lease = lease;
        }

        public synchronized void send(SshDevJobProtocol.Request request) throws IOException {
            SshDevJobProtocol.write(lease.channel().getInvertedIn(), request);
        }

        public SshDevJobProtocol.Event read() throws IOException {
            return SshDevJobProtocol.read(lease.channel().getInvertedOut(), SshDevJobProtocol.Event.class);
        }

        @Override public void close() throws IOException {
            lease.close();
        }
    }
}
