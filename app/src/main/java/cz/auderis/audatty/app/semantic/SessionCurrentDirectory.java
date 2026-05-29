package cz.auderis.audatty.app.semantic;

import java.time.Instant;

public record SessionCurrentDirectory(
        String uri,
        String host,
        String path,
        Instant observedAt) {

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
        if (observedAt == null) {
            throw new IllegalArgumentException("Observation time must be specified");
        }
    }

}
