package cz.auderis.audatty.app.semantic;

import java.time.Instant;
import java.util.Map;

/**
 * Carries semantic observation data across semantic session boundaries.
 */

public record SemanticObservation(
        String kind,
        String value,
        String source,
        SemanticObservationConfidence confidence,
        Instant observedAt,
        Map<String, String> evidence) {

    public SemanticObservation {
        if (kind == null || kind.isBlank()) {
            throw new IllegalArgumentException("Observation kind must be specified");
        }
        if (value == null) {
            value = "";
        }
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("Observation source must be specified");
        }
        if (confidence == null) {
            throw new IllegalArgumentException("Observation confidence must be specified");
        }
        if (observedAt == null) {
            throw new IllegalArgumentException("Observation time must be specified");
        }
        evidence = evidence == null ? Map.of() : Map.copyOf(evidence);
    }

}
