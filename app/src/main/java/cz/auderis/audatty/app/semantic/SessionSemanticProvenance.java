package cz.auderis.audatty.app.semantic;

import java.time.Instant;

/**
 * Carries session semantic provenance data across semantic session boundaries.
 */

public record SessionSemanticProvenance(
        String source,
        SemanticObservationConfidence confidence,
        Instant observedAt) {

    public SessionSemanticProvenance {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("Semantic source must be specified");
        }
        if (confidence == null) {
            throw new IllegalArgumentException("Semantic confidence must be specified");
        }
        if (observedAt == null) {
            throw new IllegalArgumentException("Observation time must be specified");
        }
    }

}
