package cz.auderis.audatty.settings;

import java.util.UUID;

/**
 * Carries input sequence data across persisted settings boundaries.
 */

public record InputSequence(String id, String name, String text) {

    public InputSequence {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID()
                     .toString();
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Input sequence name must be specified");
        }
        if (text == null) {
            text = "";
        }
    }

    /**
     * Handles the with name and text operation.
     */
    public InputSequence withNameAndText(String newName, String newText) {
        return new InputSequence(id, newName, newText);
    }

}
