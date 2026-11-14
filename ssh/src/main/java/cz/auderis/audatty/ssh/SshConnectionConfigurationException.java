package cz.auderis.audatty.ssh;

import java.io.IOException;

/** A connection stopped before login with application-authored recovery guidance. */
public final class SshConnectionConfigurationException extends IOException {
    private static final long serialVersionUID = 1L;

    private final Reason reason;

    SshConnectionConfigurationException(Reason reason) {
        super(reason.guidance);
        this.reason = reason;
    }

    public String reason() {
        return reason.name();
    }

    enum Reason {
        OPENSSH_ENDPOINT_RULE("A matching OpenSSH rule points to a different SSH endpoint. Check the host, port, and account in Effective Settings."),
        OPENSSH_PROXY_RULE("A matching OpenSSH ProxyJump or ProxyCommand rule requires a proxy. This attempt was stopped before connecting directly. Check the rule in Effective Settings, then use the required proxy or choose a direct profile.");

        private final String guidance;

        Reason(String guidance) {
            this.guidance = guidance;
        }
    }
}
