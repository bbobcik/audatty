package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.io.Serial;

/** An authentication failure safe to report outside the SSH client. */
public final class SshAuthenticationException extends IOException {
    @Serial
    private static final long serialVersionUID = 1L;

    SshAuthenticationException(String message) {
        super(message);
    }
}
