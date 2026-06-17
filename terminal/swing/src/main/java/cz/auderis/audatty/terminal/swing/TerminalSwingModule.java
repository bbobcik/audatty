package cz.auderis.audatty.terminal.swing;

import com.google.inject.AbstractModule;
import com.google.inject.Scopes;
import lombok.extern.slf4j.Slf4j;

/**
 * Guice module for Swing terminal bindings.
 * <p>
 * The module binds the interactive {@link TerminalPanel} as a singleton so app
 * assembly can inject a single terminal surface without knowing construction
 * details from this package.
 */

@Slf4j
public final class TerminalSwingModule extends AbstractModule {

    /**
     * {@inheritDoc}
     */
    @Override
    protected void configure() {
        log.info("Configuring terminal Swing Guice bindings");
        bind(TerminalPanel.class).in(Scopes.SINGLETON);
        log.info("Terminal Swing Guice bindings configured");
    }
}
