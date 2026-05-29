package cz.auderis.audatty.app;

import com.google.inject.AbstractModule;
import com.google.inject.Provides;
import com.google.inject.multibindings.OptionalBinder;
import cz.auderis.audatty.app.policy.DefaultTerminalFeaturePolicyService;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import cz.auderis.audatty.mcp.server.McpServerModule;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.SettingsModule;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.ssh.ApacheMinaSshShellSessionConnector;
import cz.auderis.audatty.ssh.ApacheMinaSftpTransferService;
import cz.auderis.audatty.ssh.SshModule;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SftpTransferService;
import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.ssh.hostkey.HostKeyPrompt;
import cz.auderis.audatty.ssh.hostkey.KnownHostsStore;
import cz.auderis.audatty.ssh.probe.ApacheMinaSshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.terminal.swing.TerminalSwingModule;

import java.nio.file.Path;

public final class AudattyModule extends AbstractModule {

    @Override
    protected void configure() {
        install(new SettingsModule());
        install(new McpServerModule());
        install(new AppMcpModule());
        install(new SshModule());
        install(new TerminalSwingModule());
        OptionalBinder.newOptionalBinder(binder(), McpApprovalHandler.class)
                .setBinding()
                .to(SwingMcpApprovalHandler.class);
        bind(HostKeyPrompt.class).to(SwingHostKeyPrompt.class);
        bind(SshShellSessionConnector.class).to(ApacheMinaSshShellSessionConnector.class);
        bind(SshProbeExecutor.class).to(ApacheMinaSshProbeExecutor.class);
        bind(SftpTransferService.class).to(ApacheMinaSftpTransferService.class);
        bind(TerminalFeaturePolicyService.class).to(DefaultTerminalFeaturePolicyService.class);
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
