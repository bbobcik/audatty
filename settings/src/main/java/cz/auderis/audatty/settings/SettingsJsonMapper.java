package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;

public final class SettingsJsonMapper {

    private final ObjectMapper objectMapper;

    public SettingsJsonMapper() {
        this.objectMapper = new ObjectMapper().findAndRegisterModules();
    }

    public ObjectMapper objectMapper() {
        return objectMapper;
    }
}
