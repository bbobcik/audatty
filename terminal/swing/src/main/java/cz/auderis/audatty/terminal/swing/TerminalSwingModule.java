package cz.auderis.audatty.terminal.swing;

import com.google.inject.AbstractModule;
import com.google.inject.Scopes;

public final class TerminalSwingModule extends AbstractModule {

    @Override
    protected void configure() {
        bind(TerminalPanel.class).in(Scopes.SINGLETON);
    }
}
