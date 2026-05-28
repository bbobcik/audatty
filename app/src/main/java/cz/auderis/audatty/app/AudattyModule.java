package cz.auderis.audatty.app;

import com.google.inject.AbstractModule;
import cz.auderis.audatty.settings.SettingsModule;
import cz.auderis.audatty.ssh.SshModule;
import cz.auderis.audatty.terminal.swing.TerminalSwingModule;

public final class AudattyModule extends AbstractModule {

    @Override
    protected void configure() {
        install(new SettingsModule());
        install(new SshModule());
        install(new TerminalSwingModule());
    }
}
