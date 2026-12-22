package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.config.TerminalPreferenceMapper;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.terminal.core.TerminalParserPluginRegistry;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;

import java.util.UUID;
import java.util.function.Supplier;

/** Creates each terminal and its coordinator with a stable desktop session ordinal. */
public final class SessionTerminalFactory {
    private static final TerminalSize DEFAULT_TERMINAL_SIZE = new TerminalSize(80, 24);
    private long nextOrdinal;

    public SessionTerminalFactory() {}

    public ActiveSessionNode create(SavedServerProfile profile, EffectiveConnectionSettings effective,
                             Supplier<ExecutionContext.Environment> environment, SshShellSessionConnector connector,
                             TerminalFeaturePolicyService featurePolicy) {
        var screen = new TerminalScreen(DEFAULT_TERMINAL_SIZE, effective.terminalPreferences().scrollbackSize());
        var parser = TerminalParserPluginRegistry.defaults().select(effective.terminalPreferences().parserPluginId());
        var panel = new TerminalPanel(screen, parser);
        HelpSurfaces.mark(panel, "terminal");
        panel.applyPreferences(TerminalPreferenceMapper.from(effective.terminalPreferences()));
        var coordinator = new TerminalSessionCoordinator(panel, connector, featurePolicy);
        coordinator.setEnvironment(environment.get());
        var node = new ActiveSessionNode(UUID.randomUUID().toString(), ++nextOrdinal, profile.name(),
                profile.presentationTitle(), panel, coordinator);
        return node;
    }
}
