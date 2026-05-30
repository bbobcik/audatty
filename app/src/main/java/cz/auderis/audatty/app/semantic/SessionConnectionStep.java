package cz.auderis.audatty.app.semantic;

import java.time.Instant;

/**
 * Carries session connection step data across semantic session boundaries.
 */

public record SessionConnectionStep(
        String step,
        String status,
        String source,
        String detail,
        Instant observedAt
) {

    public SessionConnectionStep {
        if (step == null || step.isBlank()) {
            throw new IllegalArgumentException("Connection step must be specified");
        }
        status = status == null || status.isBlank() ? "UNKNOWN" : status;
        source = source == null ? "" : source;
        detail = detail == null ? "" : detail;
        if (observedAt == null) {
            throw new IllegalArgumentException("Connection step observation time must be specified");
        }
    }

}
