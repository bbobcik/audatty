package cz.auderis.audatty.app.session;

import java.time.Clock;
import java.time.Instant;

/** Cumulative shell-channel observations. Never receives payloads. */
final class ShellTraffic {
    private final Clock clock;
    private long reads, received, writes, sent;
    private Instant lastRead, lastWrite;

    ShellTraffic(Clock clock) {
        this.clock = clock;
    }

    synchronized void read(int count) {
        reads++;
        received += count;
        lastRead = clock.instant();
    }

    synchronized void written(int count) {
        writes++;
        sent += count;
        lastWrite = clock.instant();
    }

    synchronized Snapshot snapshot() {
        return new Snapshot(reads, received, lastRead, writes, sent, lastWrite);
    }

    record Snapshot(long reads, long receivedBytes, Instant lastRead, long writes, long sentBytes, Instant lastWrite) {}
}
