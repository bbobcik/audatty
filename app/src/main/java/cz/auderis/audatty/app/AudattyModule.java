package cz.auderis.audatty.app;

import com.google.inject.AbstractModule;
import com.google.inject.Provides;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.SettingsModule;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.ssh.ApacheMinaSshShellSessionConnector;
import cz.auderis.audatty.ssh.SshModule;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.hostkey.HostKeyPrompt;
import cz.auderis.audatty.ssh.hostkey.KnownHostsStore;
import cz.auderis.audatty.terminal.swing.TerminalSwingModule;

import java.nio.file.Path;

public final class AudattyModule extends AbstractModule {

    @Override
    protected void configure() {
        install(new SettingsModule());
        install(new SshModule());
        install(new TerminalSwingModule());
        bind(HostKeyPrompt.class).to(SwingHostKeyPrompt.class);
        bind(SshShellSessionConnector.class).to(ApacheMinaSshShellSessionConnector.class);
    }

    @Provides
    ApplicationSettingsStore applicationSettingsStore(SettingsJsonMapper mapper) {
        return new ApplicationSettingsStore(audattyHome().resolve("settings.json"), mapper);
    }

    @Provides
    KnownHostsStore knownHostsStore() {
        return new FileKnownHostsStore(audattyHome().resolve("known_hosts"));
    }

    @Provides
    HostKeyPolicy hostKeyPolicy(KnownHostsStore store, HostKeyPrompt prompt) {
        return new HostKeyPolicy(store, prompt);
    }

    private Path audattyHome() {
        return Path.of(System.getProperty("user.home"), ".audatty");
    }
}
