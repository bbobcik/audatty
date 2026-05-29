package cz.auderis.audatty.app.semantic;

import java.time.Instant;
import java.util.Optional;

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

    public static SessionConnectionHealth empty() {
        return new SessionConnectionHealth(0, 0, Optional.empty(), Optional.empty(), 0);
    }

}
