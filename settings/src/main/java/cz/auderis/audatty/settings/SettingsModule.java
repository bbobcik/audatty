package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.AbstractModule;

public final class SettingsModule extends AbstractModule {

    @Override
    protected void configure() {
        bind(ObjectMapper.class).toInstance(new SettingsJsonMapper().objectMapper());
        bind(ApplicationSettings.class).toInstance(ApplicationSettings.defaults());
    }
}
