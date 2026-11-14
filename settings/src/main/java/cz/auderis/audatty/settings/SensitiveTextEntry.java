package cz.auderis.audatty.settings;

import java.util.UUID;

/**
 * Carries sensitive text entry data across persisted settings boundaries.
 */

public record SensitiveTextEntry(String id, String name) {

    public SensitiveTextEntry {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID()
                     .toString();
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Sensitive text entry name must be specified");
        }
    }

    /**
     * Renames the entry without changing its identity.
     */
    public SensitiveTextEntry withName(String newName) {
        return new SensitiveTextEntry(id, newName);
    }
}
