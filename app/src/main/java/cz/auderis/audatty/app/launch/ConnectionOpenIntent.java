package cz.auderis.audatty.app.launch;

import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKind;

import java.net.URI;

/** Explicit, source-qualified request to review a saved connection. */
public record ConnectionOpenIntent(ConnectionNodeKey profile) implements LaunchIntent {
    public static ConnectionOpenIntent parse(String value) {
        if (value == null || value.length() > 512) {
            throw invalid();
        }
        String reference = value;
        if (value.startsWith("audatty:")) {
            var uri = URI.create(value);
            if (!"audatty".equals(uri.getScheme()) || !"connection".equals(uri.getHost())
                    || uri.getRawUserInfo() != null || uri.getPort() != -1
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw invalid();
            }
            String path = uri.getPath();
            if (path == null || !path.startsWith("/v1/")) {
                throw invalid();
            }
            reference = path.substring("/v1/".length());
        }
        if (!reference.matches("server:[A-Za-z0-9_.-]{1,128}:[A-Za-z0-9_.:-]{1,256}")) {
            throw invalid();
        }
        ConnectionNodeKey key = ConnectionNodeKey.parse(reference);
        if (key.kind() != ConnectionNodeKind.SERVER || !key.externalForm().equals(reference)) {
            throw invalid();
        }
        return new ConnectionOpenIntent(key);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Use a source-qualified server reference or an audatty://connection/v1/ link.");
    }
}
