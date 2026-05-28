package cz.auderis.audatty.ssh;

import java.nio.file.Path;

public sealed interface SshAuthentication permits SshAuthentication.Password, SshAuthentication.PublicKeyFile {

    record Password(char[] password) implements SshAuthentication {
        public Password {
            password = password == null ? new char[0] : password.clone();
        }

        @Override
        public char[] password() {
            return password.clone();
        }
    }

    record PublicKeyFile(Path privateKeyFile) implements SshAuthentication {
        public PublicKeyFile {
            if (privateKeyFile == null) {
                throw new IllegalArgumentException("Private key file must be specified");
            }
        }
    }
}
