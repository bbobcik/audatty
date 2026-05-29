package cz.auderis.audatty.terminal.swing;

import com.google.inject.AbstractModule;
import com.google.inject.Scopes;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class TerminalSwingModule extends AbstractModule {

    @Override
    protected void configure() {
        log.info("Configuring terminal Swing Guice bindings");
        bind(TerminalPanel.class).in(Scopes.SINGLETON);
        log.info("Terminal Swing Guice bindings configured");
    }
}
