package cz.auderis.audatty.settings;

import java.util.UUID;

public record SensitiveTextEntry(String id, String name, String text) {

    public SensitiveTextEntry {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Sensitive text entry name must be specified");
        }
        if (text == null) {
            text = "";
        }
    }

    public SensitiveTextEntry withNameAndText(String newName, String newText) {
        return new SensitiveTextEntry(id, newName, newText);
    }
}
