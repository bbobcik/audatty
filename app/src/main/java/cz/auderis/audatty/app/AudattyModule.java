package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.presentation.PresentationWindow;
import cz.auderis.audatty.app.gui.mcp.SwingMcpApprovalHandler;

import com.google.inject.AbstractModule;
import com.google.inject.Provides;
import com.google.inject.multibindings.OptionalBinder;
import cz.auderis.audatty.app.config.AppConfigurationTabModule;
import cz.auderis.audatty.app.mcp.AppMcpModule;
import cz.auderis.audatty.app.mcp.DevJobAccess;
import cz.auderis.audatty.app.mcp.IncidentHandoffAccess;
import cz.auderis.audatty.app.mcp.AppVersionSource;
import cz.auderis.audatty.app.mcp.PresentationStatusSource;
import cz.auderis.audatty.app.mcp.LifecycleQueue;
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
import lombok.extern.slf4j.Slf4j;

import java.nio.file.Path;

/**
 * Provides audatty module behavior for desktop application code.
 */

@Slf4j
public final class AudattyModule extends AbstractModule {
    private final Path profile;

    @Provides
    cz.auderis.audatty.app.snippets.SnippetLibrary snippetLibrary() {
        return new cz.auderis.audatty.app.snippets.SnippetLibrary(profile);
    }

    public AudattyModule() {
        this(ApplicationPaths.audattyHome());
    }

    AudattyModule(Path profile) {
        this.profile = profile;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void configure() {
        log.info("Configuring Audatty Guice module");
        install(new SettingsModule());
        log.debug("Installed SettingsModule");
        install(new McpServerModule());
        log.debug("Installed McpServerModule");
        install(new AppMcpModule());
        log.debug("Installed AppMcpModule");
        install(new AppConfigurationTabModule());
        log.debug("Installed AppConfigurationTabModule");
        install(new SshModule());
        log.debug("Installed SshModule");
        install(new TerminalSwingModule());
        log.debug("Installed TerminalSwingModule");
        OptionalBinder.newOptionalBinder(binder(), McpApprovalHandler.class)
                      .setBinding()
                      .to(SwingMcpApprovalHandler.class);
        bind(HostKeyPrompt.class).to(SwingHostKeyPrompt.class);
        bind(SshShellSessionConnector.class).to(ApacheMinaSshShellSessionConnector.class);
        bind(SshProbeExecutor.class).to(ApacheMinaSshProbeExecutor.class);
        bind(SftpTransferService.class).to(ApacheMinaSftpTransferService.class);
        bind(TerminalFeaturePolicyService.class).to(DefaultTerminalFeaturePolicyService.class);
        bind(DevJobAccess.class).to(DevJobService.class);
        bind(IncidentHandoffAccess.class).to(IncidentHandoffService.class);
        bind(AppVersionSource.class).toInstance(AudattyVersion::value);
        bind(PresentationStatusSource.class).toInstance(PresentationWindow::isPresenting);
        bind(LifecycleQueue.class).toInstance(javax.swing.SwingUtilities::invokeLater);
        log.info("Audatty Guice module configured");
    }

    @Provides
    ApplicationSettingsStore applicationSettingsStore(SettingsJsonMapper mapper) {
        Path path = profile.resolve("settings.json");
        log.debug("Providing ApplicationSettingsStore path={}", path);
        return new ApplicationSettingsStore(path, mapper);
    }

    @Provides
    KnownHostsStore knownHostsStore() {
        Path path = profile.resolve("known_hosts");
        log.debug("Providing KnownHostsStore path={}", path);
        return new FileKnownHostsStore(path);
    }

    @Provides
    HostKeyPolicy hostKeyPolicy(KnownHostsStore store, HostKeyPrompt prompt) {
        final String storeClassName = store.getClass()
                                           .getName();
        final String promptClassName = prompt.getClass()
                                             .getName();
        log.debug("Providing HostKeyPolicy store={} prompt={}", storeClassName, promptClassName);
        return new HostKeyPolicy(store, prompt);
    }
}
