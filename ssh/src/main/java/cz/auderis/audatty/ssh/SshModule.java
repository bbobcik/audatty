package cz.auderis.audatty.ssh;

import com.google.inject.AbstractModule;

public final class SshModule extends AbstractModule {

    @Override
    protected void configure() {
        bind(SshClientFactory.class);
    }
}
