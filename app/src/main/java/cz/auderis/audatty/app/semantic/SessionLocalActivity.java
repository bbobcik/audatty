package cz.auderis.audatty.app.semantic;

import java.time.Instant;
import java.util.Map;

/**
 * Carries session local activity data across semantic session boundaries.
 */

public record SessionLocalActivity(
        SessionLocalActivityType type,
        String source,
        Instant observedAt,
        Map<String, String> attributes) {

    public SessionLocalActivity {
        if (type == null) {
            throw new IllegalArgumentException("Local activity type must be specified");
        }
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("Local activity source must be specified");
        }
        if (observedAt == null) {
            throw new IllegalArgumentException("Observation time must be specified");
        }
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

}
