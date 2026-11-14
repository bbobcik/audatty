package cz.auderis.audatty.ssh;

import org.apache.sshd.agent.SshAgent;
import org.apache.sshd.agent.SshAgentFactory;
import org.apache.sshd.agent.SshAgentKeyConstraint;
import org.apache.sshd.agent.SshAgentServer;
import org.apache.sshd.common.FactoryManager;
import org.apache.sshd.common.channel.ChannelFactory;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.session.ConnectionService;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionContext;

import java.io.IOException;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.List;
import java.util.Map;

/** Adapts an explicitly supplied local signer for this connection, with no forwarding channels. */
final class SelectedSshAgentFactory implements SshAgentFactory {
    private final SshAuthentication.AgentIdentity identity;

    SelectedSshAgentFactory(SshAuthentication.AgentIdentity identity) {
        this.identity = identity;
    }

    @Override
    public List<ChannelFactory> getChannelForwardingFactories(FactoryManager manager) {
        return List.of();
    }

    @Override
    public SshAgent createClient(Session session, FactoryManager manager) throws IOException {
        try {
            for (var candidate : identity.localAgent().getIdentities()) {
                if (KeyUtils.compareKeys(candidate.getKey(), identity.publicKey())) {
                    return new SelectedSigner();
                }
            }
        } catch (IOException | RuntimeException failure) {
            throw new SshAuthenticationException("The selected local agent could not be read");
        }
        throw new SshAuthenticationException("The selected identity is not available in the local agent");
    }

    @Override
    public SshAgentServer createServer(ConnectionService service) throws IOException {
        throw new IOException("This local agent does not permit forwarding");
    }

    private final class SelectedSigner implements SshAgent {
        @Override
        public Iterable<? extends Map.Entry<PublicKey, String>> getIdentities() {
            return List.of(Map.entry(identity.publicKey(), ""));
        }

        @Override
        public Map.Entry<String, byte[]> sign(SessionContext session, PublicKey key, String algorithm, byte[] data)
                throws IOException {
            if (!KeyUtils.compareKeys(identity.publicKey(), key)) {
                throw new IOException("SSH attempted to sign with an unselected agent key");
            }
            return identity.localAgent().sign(session, identity.publicKey(), algorithm, data);
        }

        @Override
        public boolean isOpen() {
            return identity.localAgent().isOpen();
        }

        @Override
        public void close() {
            // The caller owns the local agent.
        }

        @Override
        public void addIdentity(KeyPair key, String comment, SshAgentKeyConstraint... constraints) {
            throw new UnsupportedOperationException("Read-only local agent");
        }

        @Override
        public void removeIdentity(PublicKey key) {
            throw new UnsupportedOperationException("Read-only local agent");
        }

        @Override
        public void removeAllIdentities() {
            throw new UnsupportedOperationException("Read-only local agent");
        }
    }
}
