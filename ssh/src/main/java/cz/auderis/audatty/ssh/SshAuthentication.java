package cz.auderis.audatty.ssh;

import org.apache.sshd.agent.SshAgent;

import java.nio.file.Path;
import java.security.PublicKey;
import java.util.Objects;

/**
 * Defines the contract for ssh authentication integrations in SSH transport code.
 */

public sealed interface SshAuthentication permits
        SshAuthentication.Password, SshAuthentication.PublicKeyFile, SshAuthentication.KeyboardInteractive,
        SshAuthentication.AgentIdentity {

    /**
     * Carries password data across SSH transport boundaries.
     */
    record Password(char[] password) implements SshAuthentication {
        public Password {
            password = password == null ? new char[0] : password.clone();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public char[] password() {
            return password.clone();
        }
    }

    /**
     * Provides public key file behavior for the surrounding package.
     */
    record PublicKeyFile(Path privateKeyFile, SshAuthPrompt.Passphrase passphrasePrompt, Path certificateFile) implements SshAuthentication {
        public PublicKeyFile(Path privateKeyFile) {
            this(privateKeyFile, null);
        }

        public PublicKeyFile(Path privateKeyFile, SshAuthPrompt.Passphrase passphrasePrompt) {
            this(privateKeyFile, passphrasePrompt, null);
        }

        public PublicKeyFile {
            if (privateKeyFile == null) {
                throw new IllegalArgumentException("Private key file must be specified");
            }
        }
    }

    /** An SSH login whose server challenges require explicit answers. */
    record KeyboardInteractive(SshAuthPrompt.Challenge challengePrompt) implements SshAuthentication {
        public KeyboardInteractive {
            Objects.requireNonNull(challengePrompt);
        }
    }

    /** A caller-supplied local agent and the one identity selected for the destination. */
    record AgentIdentity(PublicKey publicKey, SshAgent localAgent, SshAuthPrompt.AgentApproval approval) implements SshAuthentication {
        public AgentIdentity {
            Objects.requireNonNull(publicKey);
            Objects.requireNonNull(localAgent);
            Objects.requireNonNull(approval);
        }
    }
}
