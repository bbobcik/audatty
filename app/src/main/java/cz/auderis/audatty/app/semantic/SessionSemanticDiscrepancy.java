package cz.auderis.audatty.app.semantic;

import java.time.Instant;

/**
 * Carries session semantic discrepancy data across semantic session boundaries.
 */

public record SessionSemanticDiscrepancy(
        String type,
        String severity,
        String source,
        Instant observedAt
) {

    public SessionSemanticDiscrepancy {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Discrepancy type must be specified");
        }
        severity = severity == null || severity.isBlank() ? "INFO" : severity;
        source = source == null ? "" : source;
        if (observedAt == null) {
            throw new IllegalArgumentException("Discrepancy observation time must be specified");
        }
    }

}
