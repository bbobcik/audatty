package cz.auderis.audatty.app.semantic;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Carries session command transcript entry data across semantic session boundaries.
 */

public record SessionCommandTranscriptEntry(
        long sequence,
        String remoteHost,
        String currentDirectory,
        Instant startedAt,
        Instant finishedAt,
        Integer exitStatus,
        long outputStartBytes,
        long outputEndBytes,
        boolean complete,
        SessionSemanticProvenance provenance) {

    public SessionCommandTranscriptEntry {
        if (sequence < 1) {
            throw new IllegalArgumentException("Command transcript sequence must be positive");
        }
        remoteHost = remoteHost == null ? "" : remoteHost;
        currentDirectory = currentDirectory == null ? "" : currentDirectory;
        if (startedAt == null) {
            throw new IllegalArgumentException("Command transcript start time must be specified");
        }
        if (finishedAt != null && finishedAt.isBefore(startedAt)) {
            throw new IllegalArgumentException("Command transcript finish time must not be before start time");
        }
        outputStartBytes = Math.max(0, outputStartBytes);
        outputEndBytes = Math.max(outputStartBytes, outputEndBytes);
        if (provenance == null) {
            provenance = new SessionSemanticProvenance(
                    "OSC133",
                    complete ? SemanticObservationConfidence.MEDIUM : SemanticObservationConfidence.LOW,
                    finishedAt == null ? startedAt : finishedAt);
        }
    }

    /**
     * Handles the optional exit status operation.
     */
    public Optional<Integer> optionalExitStatus() {
        return Optional.ofNullable(exitStatus);
    }

    /**
     * Handles the duration operation.
     */
    public Optional<Duration> duration() {
        return optionalFinishedAt().map(finished -> Duration.between(startedAt, finished));
    }

    /**
     * Handles the optional finished at operation.
     */
    public Optional<Instant> optionalFinishedAt() {
        return Optional.ofNullable(finishedAt);
    }

    /**
     * Handles the output bytes operation.
     */
    public long outputBytes() {
        return outputEndBytes - outputStartBytes;
    }

    /**
     * Returns whether failed is true for the current state.
     */
    public boolean failed() {
        return exitStatus != null && exitStatus != 0;
    }

}
