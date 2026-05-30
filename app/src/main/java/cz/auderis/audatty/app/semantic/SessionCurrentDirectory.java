package cz.auderis.audatty.app.semantic;

import java.time.Instant;

/**
 * Carries session current directory data across semantic session boundaries.
 */

public record SessionCurrentDirectory(
        String uri,
        String host,
        String path,
        String expectedHost,
        boolean hostMismatch,
        Instant observedAt,
        SessionSemanticProvenance provenance) {

    public SessionCurrentDirectory(String uri, String host, String path, Instant observedAt) {
        this(uri, host, path, "", false, observedAt);
    }

    public SessionCurrentDirectory(
            String uri,
            String host,
            String path,
            String expectedHost,
            boolean hostMismatch,
            Instant observedAt
    ) {
        this(uri, host, path, expectedHost, hostMismatch, observedAt, osc7Provenance(observedAt));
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
        if (provenance == null) {
            provenance = osc7Provenance(observedAt);
        }
    }

    private static SessionSemanticProvenance osc7Provenance(Instant observedAt) {
        return new SessionSemanticProvenance("OSC7", SemanticObservationConfidence.MEDIUM, observedAt);
    }

}
