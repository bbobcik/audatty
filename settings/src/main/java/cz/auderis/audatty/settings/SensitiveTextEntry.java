package cz.auderis.audatty.settings;

import java.util.UUID;

/**
 * Carries sensitive text entry data across persisted settings boundaries.
 */

public record SensitiveTextEntry(String id, String name, String text) {

    public SensitiveTextEntry {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID()
                     .toString();
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Sensitive text entry name must be specified");
        }
        if (text == null) {
            text = "";
        }
    }

    /**
     * Handles the with name and text operation.
     */
    public SensitiveTextEntry withNameAndText(String newName, String newText) {
        return new SensitiveTextEntry(id, newName, newText);
    }
}
