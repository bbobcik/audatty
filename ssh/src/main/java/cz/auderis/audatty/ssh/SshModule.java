package cz.auderis.audatty.ssh;

import com.google.inject.AbstractModule;
import lombok.extern.slf4j.Slf4j;

/**
 * Provides ssh module behavior for SSH transport code.
 */

@Slf4j
public final class SshModule extends AbstractModule {

    /**
     * {@inheritDoc}
     */
    @Override
    protected void configure() {
        log.info("Configuring SSH Guice bindings");
        bind(SshClientFactory.class);
        log.info("SSH Guice bindings configured");
    }
}
