package cz.auderis.audatty.app.semantic;

import java.time.Instant;
import java.util.Optional;

/**
 * Carries session connection health data across semantic session boundaries.
 */

public record SessionConnectionHealth(
        long bytesReceived,
        long bytesSent,
        Optional<Instant> lastReceivedAt,
        Optional<Instant> lastSentAt,
        int reconnectCount
) {

    public SessionConnectionHealth {
        bytesReceived = Math.max(0, bytesReceived);
        bytesSent = Math.max(0, bytesSent);
        lastReceivedAt = lastReceivedAt == null ? Optional.empty() : lastReceivedAt;
        lastSentAt = lastSentAt == null ? Optional.empty() : lastSentAt;
        reconnectCount = Math.max(0, reconnectCount);
    }

    /**
     * Handles the empty operation.
     */
    public static SessionConnectionHealth empty() {
        return new SessionConnectionHealth(0, 0, Optional.empty(), Optional.empty(), 0);
    }

}
