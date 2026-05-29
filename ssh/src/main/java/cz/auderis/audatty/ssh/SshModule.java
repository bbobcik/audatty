package cz.auderis.audatty.ssh;

import com.google.inject.AbstractModule;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class SshModule extends AbstractModule {

    @Override
    protected void configure() {
        log.info("Configuring SSH Guice bindings");
        bind(SshClientFactory.class);
        log.info("SSH Guice bindings configured");
    }
}
