package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.core.JsonParser;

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
                .disable(JsonParser.Feature.INCLUDE_SOURCE_IN_LOCATION)
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /**
     * Handles the object mapper operation.
     */
    public ObjectMapper objectMapper() {
        return objectMapper;
    }
}
