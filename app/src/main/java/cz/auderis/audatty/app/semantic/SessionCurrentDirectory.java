package cz.auderis.audatty.app.semantic;

import java.time.Instant;

public record SessionCurrentDirectory(
        String uri,
        String host,
        String path,
        String expectedHost,
        boolean hostMismatch,
        Instant observedAt) {

    public SessionCurrentDirectory(String uri, String host, String path, Instant observedAt) {
        this(uri, host, path, "", false, observedAt);
    }

    public SessionCurrentDirectory {
        if (uri == null || uri.isBlank()) {
            throw new IllegalArgumentException("Current-directory URI must be specified");
        }
        if (host == null) {
            host = "";
        }
        if (path == null) {
            path = "";
        }
        if (expectedHost == null) {
            expectedHost = "";
        }
        if (observedAt == null) {
            throw new IllegalArgumentException("Observation time must be specified");
        }
    }

}
