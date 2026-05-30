package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * Provides settings json mapper behavior for persisted settings code.
 */

public final class SettingsJsonMapper {

    private final ObjectMapper objectMapper;

    /**
     * Coordinates the settings json mapper helper behavior for the surrounding workflow.
     */
    public SettingsJsonMapper() {
        this.objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /**
     * Handles the object mapper operation.
     */
    public ObjectMapper objectMapper() {
        return objectMapper;
    }
}
