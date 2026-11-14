package cz.auderis.audatty.ssh;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Defines the contract for ssh authentication integrations in SSH transport code.
 */

public sealed interface SshAuthentication permits
        SshAuthentication.Password, SshAuthentication.PublicKeyFile, SshAuthentication.KeyboardInteractive {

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
    record PublicKeyFile(Path privateKeyFile, SshAuthPrompt.Passphrase passphrasePrompt) implements SshAuthentication {
        public PublicKeyFile(Path privateKeyFile) {
            this(privateKeyFile, null);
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
}
