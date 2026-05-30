package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.AbstractModule;
import lombok.extern.slf4j.Slf4j;

/**
 * Provides settings module behavior for persisted settings code.
 */

@Slf4j
public final class SettingsModule extends AbstractModule {

    /**
     * {@inheritDoc}
     */
    @Override
    protected void configure() {
        log.info("Configuring settings Guice bindings");
        bind(ObjectMapper.class).toInstance(new SettingsJsonMapper().objectMapper());
        bind(ApplicationSettings.class).toInstance(ApplicationSettings.defaults());
        log.info("Settings Guice bindings configured");
    }
}
