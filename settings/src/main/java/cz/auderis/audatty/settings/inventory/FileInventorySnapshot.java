package cz.auderis.audatty.settings.inventory;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** The complete result of one successful inventory load. */
public record FileInventorySnapshot(Instant loadedAt, List<FileInventoryProfile> profiles) {
    static final int MAX_PROFILES = 10_000;

    public FileInventorySnapshot {
        Objects.requireNonNull(loadedAt);
        profiles = List.copyOf(profiles);
        if (profiles.size() > MAX_PROFILES) {
            throw new IllegalArgumentException("Too many inventory profiles");
        }
        var ids = new HashSet<String>();
        for (FileInventoryProfile profile : profiles) {
            if (!ids.add(profile.id())) {
                throw new IllegalArgumentException("Duplicate inventory profile ID");
            }
        }
    }
}
