package cz.auderis.audatty.ssh;

import java.nio.file.Path;

/**
 * Defines the contract for ssh authentication integrations in SSH transport code.
 */

public sealed interface SshAuthentication permits SshAuthentication.Password, SshAuthentication.PublicKeyFile {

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
    record PublicKeyFile(Path privateKeyFile) implements SshAuthentication {
        public PublicKeyFile {
            if (privateKeyFile == null) {
                throw new IllegalArgumentException("Private key file must be specified");
            }
        }
    }
}
