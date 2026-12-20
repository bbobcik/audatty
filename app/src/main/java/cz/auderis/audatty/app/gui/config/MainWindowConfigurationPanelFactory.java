package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import com.google.inject.Inject;
import cz.auderis.audatty.app.config.ConfigurationEditorPanel;
import cz.auderis.audatty.app.config.ConfigurationEditorContext;
import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import cz.auderis.audatty.app.config.ConfigurationTarget;
import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.app.gui.SettingsLabels;
import cz.auderis.audatty.settings.ConfigurationEditCapability;
import cz.auderis.audatty.settings.ConfigurationScope;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SshKeepaliveSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.Font;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.addInheritedRow;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.choiceRenderer;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.editorPanel;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.inheritedCombo;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.selectedNullable;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.spinnerValue;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.watchProblem;

/**
 * Builds the configuration workspace panels used by the main window.
 */
@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class MainWindowConfigurationPanelFactory {

    private final ConfigurationPanelAssembler configurationPanelAssembler;

    /**
     * Builds a tabbed editor for an internal group.
     */
    public JComponent groupPanel(JFrame frame, GroupConfigurationModel group, MainWindowConfigurationController controller) {
        SwitchingConfigurationTabModel model = new SwitchingConfigurationTabModel();
        model.beginDraft(new ConfigurationDraft.Group(group.name(), group.authenticationSettings(), group.terminalPreferences(),
                controller.displayAppearanceProfiles()), controller);
        model.registerTab("group.main", ignored -> groupMainPanel(group, model, "group.main"));
        model.registerTab("group.authentication", ignored -> groupAuthenticationPanel(frame, group, model, "group.authentication"));
        TerminalVisualConfigurationTab.register(model, "group.visual", controller.canEditTerminalVisual(group),
                "Saved to this group in Audatty.", frame, group::terminalPreferences,
                () -> controller.ancestorTerminalPreferences(group), controller);
        model.registerTab("group.shell", ignored -> terminalShellIntegrationPanel(group::terminalPreferences,
                controller.ancestorTerminalPreferences(group), model, "group.shell"));
        model.registerTab("group.timeout", ignored -> ShellTimeoutConfigurationTab.build(group::terminalPreferences,
                controller.ancestorTerminalPreferences(group), model, "group.timeout"));
        registerNotifications(model, "group.notifications", group::terminalPreferences,
                () -> controller.ancestorNotifications(group), controller.canEditTerminalVisual(group));
        var sequences = controller.inputSequences(frame);
        registerSequences(model, "group.sequences", sequences);
        registerVariables(model, "group.variables", frame, controller);
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, groupTarget(group), model);
        var editor = configurationPanelAssembler.assembleEditor(context);
        editor.setSequenceEditor(sequences);
        return editor;
    }

    /**
     * Builds a tabbed read-only overview for a virtual group.
     */
    public JComponent virtualGroupPanel(GroupConfigurationModel group, boolean firstAliasOnly,
                                        java.util.function.Predicate<Boolean> saveAliasView) {
        ConfigurationEditorContext context = new ConfigurationEditorContext(null, virtualGroupTarget(group), new SwitchingConfigurationTabModel(Map.of(
                "virtual-group.overview", ignored -> new VirtualGroupOverviewPanel(group.name(), group.sourceType()
                                                                                                      .toString(), group.sourceStatus(),
                        firstAliasOnly, saveAliasView))));
        return configurationPanelAssembler.assemble(context);
    }

    /**
     * Builds a tabbed editor for an internal server.
     */
    public JComponent serverPanel(JFrame frame, ServerConfigurationModel server, MainWindowConfigurationController controller) {
        SwitchingConfigurationTabModel model = new SwitchingConfigurationTabModel();
        model.beginDraft(new ConfigurationDraft.Profile(server.profile(), controller.displayAppearanceProfiles()), controller);
        model.registerTab("server.access", ignored -> serverAccessPanel(server, model, "server.access"));
        registerEffectiveSettings(model, server, controller);
        model.registerTab("server.connection", ignored -> serverConnectionPanel(server, model, "server.connection"));
        model.registerTab("server.authentication", ignored -> serverAuthenticationPanel(frame, server, controller, model, "server.authentication"));
        model.registerTab("server.network", ignored -> serverNetworkPanel(frame, server, controller, model, "server.network"));
        model.registerTab("server.shell", ignored -> serverShellIntegrationPanel(server, controller, model, "server.shell"));
        registerServerTimeout(model, "server.timeout", server, controller);
        registerNotifications(model, "server.notifications", () -> server.profile().terminalPreferences(),
                () -> controller.ancestorEffectiveSettings(server).notifications(), controller.canEditTerminalVisual(server));
        registerServerTerminalVisual(model, "server.visual", frame, server, controller);
        var sequences = controller.inputSequences(frame);
        registerSequences(model, "server.sequences", sequences);
        registerVariables(model, "server.variables", frame, controller);
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, serverTarget(server), model);
        var editor = configurationPanelAssembler.assembleEditor(context);
        editor.addHeader(profileHeader(frame, server, controller, model));
        editor.setSequenceEditor(sequences);
        return editor;
    }

    /**
     * Builds a tabbed editor for Audatty-owned overlays on a virtual server.
     */
    public JComponent virtualServerPanel(JFrame frame, ServerConfigurationModel server, MainWindowConfigurationController controller) {
        SwitchingConfigurationTabModel model = new SwitchingConfigurationTabModel();
        model.beginDraft(new ConfigurationDraft.Profile(server.profile(), controller.displayAppearanceProfiles()), controller);
        registerEffectiveSettings(model, server, controller);
        if (controller.canEditTerminalVisual(server)) {
            model.registerTab("virtual-server.main", ignored -> {
                var panel = new JPanel(new java.awt.BorderLayout());
                panel.add(new VirtualServerOverviewPanel(server.profile(), server.sourceId(), false), java.awt.BorderLayout.NORTH);
                panel.add(serverPresentationPanel(server, model, "virtual-server.main"), java.awt.BorderLayout.CENTER);
                return panel;
            });
            model.registerTab("virtual-server.shell", ignored -> terminalShellIntegrationPanel(
                    () -> server.profile().terminalPreferences(), controller.ancestorTerminalPreferences(server),
                    model, "virtual-server.shell"));
        } else {
            model.registerReadOnlyTab("virtual-server.main", ignored -> new VirtualServerOverviewPanel(server.profile(), server.sourceId(), true));
            model.registerReadOnlyTab("virtual-server.shell", ignored -> new JLabel("This source has no writable Audatty overlay."));
        }
        registerNotifications(model, "virtual-server.notifications", () -> server.profile().terminalPreferences(),
                () -> controller.ancestorEffectiveSettings(server).notifications(), controller.canEditTerminalVisual(server));
        registerServerTerminalVisual(model, "virtual-server.visual", frame, server, controller);
        if (controller.canEditTerminalVisual(server)) {
            registerServerTimeout(model, "virtual-server.timeout", server, controller);
        } else {
            model.registerReadOnlyTab("virtual-server.timeout", ignored -> new JLabel("This source has no writable Audatty overlay."));
        }
        var sequences = controller.inputSequences(frame);
        registerSequences(model, "virtual-server.sequences", sequences);
        registerVariables(model, "server.variables", frame, controller);
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, serverTarget(server), model);
        var editor = configurationPanelAssembler.assembleEditor(context);
        editor.addHeader(profileHeader(frame, server, controller, model));
        editor.setSequenceEditor(sequences);
        return editor;
    }

    private static void registerSequences(SwitchingConfigurationTabModel model, String id, ConfigurationEditorPanel.SequenceEditor catalog) {
        model.registerReadOnlyTab(id, ignored -> catalog != null ? catalog.view()
                : new JLabel("This configuration has no writable input sequence catalog."));
    }

    private static void registerVariables(SwitchingConfigurationTabModel model, String id, JFrame frame,
                                          MainWindowConfigurationController controller) {
        model.registerReadOnlyTab(id, ignored -> {
            var panel = controller.snippetVariables(frame);
            return panel == null ? new JLabel("The saved scope is unavailable.") : panel;
        });
    }

    private static void registerNotifications(SwitchingConfigurationTabModel model, String id,
            Supplier<InheritableTerminalPreferences> current,
            Supplier<cz.auderis.audatty.settings.SessionAttentionSettings> inherited, boolean editable) {
        if (!editable) {
            model.registerReadOnlyTab(id, ignored -> new JLabel("This configuration has no writable Audatty settings."));
            return;
        }
        model.registerTab(id, ignored -> {
            var panel = new ScopedNotificationsPanel(current.get().notifications(), inherited, value -> true);
            model.registerDraft(id, () -> {
                var policy = panel.policy();
                return draft -> draft.editTerminal(prefs -> prefs.withNotifications(policy));
            }, () -> panel.setPolicy(current.get().notifications()), panel);
            return panel;
        });
    }

    private ConfigurationTarget groupTarget(GroupConfigurationModel group) {
        return new ConfigurationTarget(
                ConfigurationScope.INTERNAL_GROUP,
                "internal",
                group.id(),
                group.name(),
                Set.of(ConfigurationEditCapability.GROUP_SETTINGS, ConfigurationEditCapability.AUDATTY_OVERLAY_SETTINGS));
    }

    private static void registerEffectiveSettings(SwitchingConfigurationTabModel model, ServerConfigurationModel server,
                                                  MainWindowConfigurationController controller) {
        model.registerReadOnlyTab("server.effective", ignored -> {
            var panel = new EffectiveSettingsPanel(() -> controller.explainEffectiveSettings(server));
            model.afterSave(panel::refresh);
            return panel;
        });
    }

    private ConfigurationTarget virtualGroupTarget(GroupConfigurationModel group) {
        return new ConfigurationTarget(ConfigurationScope.VIRTUAL_GROUP, group.id(), group.id(), group.name(), Set.of());
    }

    private ConfigurationTarget serverTarget(ServerConfigurationModel server) {
        return new ConfigurationTarget(
                server.persisted() ? ConfigurationScope.INTERNAL_SERVER : ConfigurationScope.VIRTUAL_SERVER,
                server.sourceId(),
                server.profile()
                      .id(),
                server.profile()
                      .name(),
                server.persisted()
                        ? Set.of(ConfigurationEditCapability.SERVER_CONNECTION_FIELDS, ConfigurationEditCapability.AUDATTY_OVERLAY_SETTINGS)
                        : Set.of(ConfigurationEditCapability.AUDATTY_OVERLAY_SETTINGS));
    }

    private JPanel groupMainPanel(
            GroupConfigurationModel group,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JTextField nameField = new JTextField(group.name(), 30);
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        panel.add(new JLabel("Group name"), "");
        panel.add(nameField, "growx, wrap");
        model.registerDraft(tabId, () -> {
            String name = nameField.getText().trim();
            if (name.isEmpty() || name.codePoints().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("Enter a valid group name.");
            }
            return draft -> {
                var groupDraft = (ConfigurationDraft.Group) draft;
                return new ConfigurationDraft.Group(name, groupDraft.authentication(), groupDraft.terminal(), groupDraft.displayAppearances());
            };
        }, () -> nameField.setText(group.name()), nameField);
        return panel;
    }

    private JPanel groupAuthenticationPanel(
            JFrame frame,
            GroupConfigurationModel group,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JComboBox<SavedServerAuthentication> authenticationBox = inheritedCombo(SavedServerAuthentication.values(),
                group.authenticationSettings().authentication(), SavedServerAuthentication.PASSWORD);
        JTextField keyField = new JTextField(group.authenticationSettings()
                                                  .privateKeyFile(), 18);
        JPanel keyPanel = fileFieldPanel(frame, keyField);
        authenticationBox.addActionListener(event -> keyPanel.setVisible(authenticationBox.getSelectedItem() == SavedServerAuthentication.PUBLIC_KEY));
        keyPanel.setVisible(authenticationBox.getSelectedItem() == SavedServerAuthentication.PUBLIC_KEY);
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        addInheritedRow(panel, "Authentication", authenticationBox, "Application default: Password", () -> authenticationBox.setSelectedItem(null));
        addInheritedRow(panel, "Private key file", keyPanel, keyField, "Application default: none", () -> keyField.setText(""));
        model.registerDraft(tabId, () -> {
            var authentication = new InheritableAuthenticationSettings(selectedNullable(authenticationBox), keyField.getText().trim());
            return draft -> {
                var groupDraft = (ConfigurationDraft.Group) draft;
                return new ConfigurationDraft.Group(groupDraft.name(), authentication, groupDraft.terminal(), groupDraft.displayAppearances());
            };
        }, () -> {
            authenticationBox.setSelectedItem(group.authenticationSettings()
                                                   .authentication());
            keyField.setText(group.authenticationSettings()
                                  .privateKeyFile());
            keyPanel.setVisible(authenticationBox.getSelectedItem() == SavedServerAuthentication.PUBLIC_KEY);
        }, authenticationBox, keyField);
        return panel;
    }

    private static JPanel profileHeader(JFrame frame, ServerConfigurationModel server,
                                        MainWindowConfigurationController controller, SwitchingConfigurationTabModel model) {
        var header = new JPanel(new MigLayout("insets 8 12, fillx, gapy 1", "[0,grow,fill][]", "[][]"));
        var title = new JLabel();
        title.putClientProperty("html.disable", true);
        title.setFont(title.getFont().deriveFont(Font.BOLD, title.getFont().getSize2D() + 3));
        var endpoint = new JLabel();
        endpoint.putClientProperty("html.disable", true);
        Runnable reload = () -> {
            var profile = server.profile();
            title.setText(profile.name());
            String host = profile.host();
            if (host.contains(":") && !host.startsWith("[")) host = "[" + host + "]";
            endpoint.setText((profile.username().isBlank() ? "" : profile.username() + "@") + host + ":" + profile.port());
            endpoint.setToolTipText(endpoint.getText());
        };
        reload.run();
        model.afterSave(reload);
        var open = new JButton("Open Session", cz.auderis.audatty.app.gui.WorkspaceIcon.CONNECT);
        open.addActionListener(event -> controller.openSession(frame, server));
        header.add(title, "cell 0 0, wmin 0");
        header.add(endpoint, "cell 0 1, wmin 0");
        header.add(open, "cell 1 0 1 2");
        return header;
    }

    private JPanel serverAccessPanel(
            ServerConfigurationModel server,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JComboBox<McpAccessPreset> mcpAccessPreset = new JComboBox<>(McpAccessPreset.values());
        mcpAccessPreset.setRenderer(choiceRenderer("None"));
        mcpAccessPreset.setSelectedItem(server.profile()
                                              .mcpAccessPreset());
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        var access = new JLabel("MCP access");
        access.setLabelFor(mcpAccessPreset);
        panel.add(access);
        panel.add(mcpAccessPreset, "growx, wrap");
        model.registerDraft(tabId, () -> {
            var preset = (McpAccessPreset) mcpAccessPreset.getSelectedItem();
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), old.name(), old.host(), old.port(),
                    old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(),
                    old.terminalPreferences(), preset, old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules()));
        }, () -> mcpAccessPreset.setSelectedItem(server.profile().mcpAccessPreset()), mcpAccessPreset);
        return panel;
    }

    private JPanel serverPresentationPanel(
            ServerConfigurationModel server,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JTextField presentationTitleField = new JTextField(server.profile()
                                                                 .presentationTitle(), 30);
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        panel.add(new JLabel("Presentation title"), "");
        panel.add(presentationTitleField, "growx, wrap");
        model.registerDraft(tabId, () -> {
            String title = presentationTitleField.getText().trim();
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), old.name(), old.host(), old.port(),
                    old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), title,
                    old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules()));
        }, () -> presentationTitleField.setText(server.profile()
                                                                                     .presentationTitle()), presentationTitleField);
        return panel;
    }

    private JPanel serverConnectionPanel(
            ServerConfigurationModel server,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        SavedServerProfile profile = server.profile();
        JTextField nameField = new JTextField(profile.name(), 24);
        JTextField hostField = new JTextField(profile.host(), 24);
        final String initialPortText = Integer.toString(profile.port());
        JTextField portField = new JTextField(initialPortText, 8);
        watchProblem(portField, () -> validatedPort(portField.getText()));
        JTextField userField = new JTextField(profile.username(), 24);
        JTextField presentationTitle = new JTextField(profile.presentationTitle(), 24);

        JPanel panel = editorPanel("[left]16[0,grow,fill]");
        connectionField(panel, "Name", nameField, 340);
        connectionField(panel, "Host", hostField, 340);
        connectionField(panel, "Port", portField, 90);
        connectionField(panel, "Username", userField, 260);
        connectionField(panel, "Presentation title", presentationTitle, 340);
        model.registerDraft(tabId, () -> {
            String name = nameField.getText().trim();
            String host = hostField.getText().trim();
            String user = userField.getText().trim();
            String title = presentationTitle.getText().trim();
            if (name.isEmpty()) throw new IllegalArgumentException("Enter a saved server name.");
            if (host.isEmpty()) throw new IllegalArgumentException("Enter a host name.");
            int port = validatedPort(portField.getText());
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), name, host, port, user,
                    old.authentication(), old.privateKeyFile(), old.startupCommand(), title, old.terminalPreferences(),
                    old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules()));
        }, () -> {
            SavedServerProfile currentProfile = server.profile();
            nameField.setText(currentProfile.name());
            hostField.setText(currentProfile.host());
            portField.setText(Integer.toString(currentProfile.port()));
            userField.setText(currentProfile.username());
            presentationTitle.setText(currentProfile.presentationTitle());
        }, nameField, hostField, portField, userField, presentationTitle);
        return panel;
    }

    private static void connectionField(JPanel panel, String caption, JTextField field, int maximumWidth) {
        var label = new JLabel(caption);
        label.setLabelFor(field);
        panel.add(label);
        panel.add(field, "growx, left, wmin 0, wmax " + maximumWidth + ", wrap");
    }

    private JPanel serverAuthenticationPanel(
            JFrame frame,
            ServerConfigurationModel server,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        SavedServerProfile profile = server.profile();
        EffectiveConnectionSettings ancestor = controller.ancestorEffectiveSettings(server);
        JComboBox<SavedServerAuthentication> authenticationBox = inheritedCombo(
                SavedServerAuthentication.values(), profile.authentication(), ancestor.authentication());
        JTextField keyField = new JTextField(profile.privateKeyFile(), 24);
        JPanel keyPanel = fileFieldPanel(frame, keyField);
        Runnable updateVisibility = () -> keyPanel.setVisible(selectedAuthentication(authenticationBox, ancestor) == SavedServerAuthentication.PUBLIC_KEY);
        authenticationBox.addActionListener(event -> {
            updateVisibility.run();
            if (keyPanel.getParent() != null) {
                keyPanel.getParent()
                        .revalidate();
                keyPanel.getParent()
                        .repaint();
            }
        });
        updateVisibility.run();

        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        addInheritedRow(panel, "Authentication", authenticationBox, "Inherited value: " + SettingsLabels.choice(ancestor.authentication()), () -> {
            authenticationBox.setSelectedItem(null);
            updateVisibility.run();
        });
        addInheritedRow(panel, "Private key file", keyPanel, keyField, ancestor.privateKeyFile()
                                                                     .isBlank() ? "Ancestor value: none" : "Ancestor value: " + ancestor.privateKeyFile(), () -> keyField.setText(""));
        var enrollment = new JButton("SSH Key Enrollment…");
        enrollment.addActionListener(event -> controller.reviewKeyEnrollment(frame, server));
        panel.add(enrollment, "skip, left, span 2, wrap, gaptop 12");
        model.registerDraft(tabId, () -> {
            var authentication = selectedNullable(authenticationBox);
            String privateKeyFile = keyField.getText().trim();
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), old.name(), old.host(), old.port(),
                    old.username(), authentication, privateKeyFile, old.startupCommand(), old.presentationTitle(),
                    old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules()));
        }, () -> {
            SavedServerProfile currentProfile = server.profile();
            authenticationBox.setSelectedItem(currentProfile.authentication());
            keyField.setText(currentProfile.privateKeyFile());
            updateVisibility.run();
        }, authenticationBox, keyField);
        return panel;
    }

    private JPanel serverNetworkPanel(
            JFrame frame,
            ServerConfigurationModel server,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        SshKeepaliveSettings keepalive = server.profile()
                                               .keepaliveSettings();
        JCheckBox keepaliveEnabledBox = new JCheckBox("Use custom SSH keepalive interval");
        keepaliveEnabledBox.setSelected(keepalive.enabled());
        JSpinner keepaliveIntervalSpinner = new JSpinner(new SpinnerNumberModel(keepalive.intervalSeconds(), 1, 86_400, 30));
        var forwardingRules = new ForwardingRulesEditor(server.profile().portForwardingRules());

        var sftp = new JButton("Open SFTP…");
        sftp.addActionListener(event -> controller.openSftpTransfer(frame, server));
        var route = new JButton("Open via Route…");
        route.addActionListener(event -> controller.reviewSshRoute(frame, server));
        var panel = new SshProfilePanel(keepaliveEnabledBox, keepaliveIntervalSpinner, forwardingRules, sftp, route);
        model.registerDraft(tabId, () -> {
            var keepaliveSettings = new SshKeepaliveSettings(keepaliveEnabledBox.isSelected(),
                    spinnerValue(keepaliveIntervalSpinner, "Enter an SSH keepalive interval from 1 to 86400 seconds."));
            var rules = forwardingRules.rules();
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), old.name(), old.host(), old.port(),
                    old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(),
                    old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), keepaliveSettings, rules));
        }, () -> {
            SshKeepaliveSettings currentKeepalive = server.profile()
                                                          .keepaliveSettings();
            keepaliveEnabledBox.setSelected(currentKeepalive.enabled());
            keepaliveIntervalSpinner.setValue(currentKeepalive.intervalSeconds());
            forwardingRules.setRules(server.profile().portForwardingRules());
        }, keepaliveEnabledBox, (JSpinner.DefaultEditor) keepaliveIntervalSpinner.getEditor(), forwardingRules);
        return panel;
    }

    private JPanel serverShellIntegrationPanel(
            ServerConfigurationModel server,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        TerminalPreferences ancestor = controller.ancestorTerminalPreferences(server);
        JComboBox<PastePolicy> pasteBox = inheritedCombo(PastePolicy.values(), server.profile().terminalPreferences().pastePolicy(),
                ancestor.pastePolicy());
        var scrollback = scrollbackField(server.profile().terminalPreferences());
        JTextField startupField = new JTextField(server.profile().startupCommand(), 24);

        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        addInheritedRow(panel, "Paste policy", pasteBox, "Inherited value: " + SettingsLabels.choice(ancestor.pastePolicy()), () -> pasteBox.setSelectedItem(null));
        addScrollbackRow(panel, scrollback, ancestor);
        var startup = new JLabel("Startup command");
        startup.setLabelFor(startupField);
        panel.add(startup);
        panel.add(startupField, "growx, wrap");
        model.registerDraft(tabId, () -> {
            var pastePolicy = selectedNullable(pasteBox);
            var lines = scrollbackLines(scrollback);
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), old.name(), old.host(), old.port(),
                    old.username(), old.authentication(), old.privateKeyFile(), startupField.getText().trim(), old.presentationTitle(),
                    old.terminalPreferences().withTerminalInput(lines, pastePolicy), old.mcpAccessPreset(), old.antiIdleSettings(),
                    old.keepaliveSettings(), old.portForwardingRules()));
        }, () -> {
            SavedServerProfile currentProfile = server.profile();
            pasteBox.setSelectedItem(currentProfile.terminalPreferences()
                                                   .pastePolicy());
            scrollback.setText(java.util.Objects.toString(currentProfile.terminalPreferences().scrollbackSize(), ""));
            startupField.setText(currentProfile.startupCommand());
        }, pasteBox, scrollback, startupField);
        return panel;
    }

    private void registerServerTerminalVisual(SwitchingConfigurationTabModel model, String tabId, JFrame frame,
                                              ServerConfigurationModel server, MainWindowConfigurationController controller) {
        String owner = server.persisted() ? "Saved to this profile in Audatty."
                : "Saved to this profile’s Audatty overlay. OpenSSH fields are read-only.";
        TerminalVisualConfigurationTab.register(model, tabId, controller.canEditTerminalVisual(server), owner,
                frame, () -> server.profile().terminalPreferences(), () -> controller.ancestorTerminalPreferences(server), controller);
    }

    private void registerServerTimeout(SwitchingConfigurationTabModel model, String id,
                                       ServerConfigurationModel server, MainWindowConfigurationController controller) {
        model.registerTab(id, ignored -> ShellTimeoutConfigurationTab.build(() -> server.profile().terminalPreferences(),
                controller.ancestorTerminalPreferences(server), model, id));
    }

    private JPanel terminalShellIntegrationPanel(
            Supplier<InheritableTerminalPreferences> current,
            TerminalPreferences ancestor,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JComboBox<PastePolicy> pasteBox = inheritedCombo(PastePolicy.values(), current.get().pastePolicy(), ancestor.pastePolicy());
        var scrollback = scrollbackField(current.get());
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        addInheritedRow(panel, "Paste policy", pasteBox, "Inherited value: " + SettingsLabels.choice(ancestor.pastePolicy()), () -> pasteBox.setSelectedItem(null));
        addScrollbackRow(panel, scrollback, ancestor);
        model.registerDraft(tabId, () -> {
            var policy = selectedNullable(pasteBox);
            var lines = scrollbackLines(scrollback);
            return draft -> draft.editTerminal(terminal -> terminal.withTerminalInput(lines, policy));
        }, () -> {
            pasteBox.setSelectedItem(current.get().pastePolicy());
            scrollback.setText(java.util.Objects.toString(current.get().scrollbackSize(), ""));
        }, pasteBox, scrollback);
        return panel;
    }

    private static JTextField scrollbackField(InheritableTerminalPreferences current) {
        var field = new JTextField(java.util.Objects.toString(current.scrollbackSize(), ""), 8);
        watchProblem(field, () -> scrollbackLines(field));
        return field;
    }

    private static void addScrollbackRow(JPanel panel, JTextField field, TerminalPreferences inherited) {
        addInheritedRow(panel, "Scrollback lines", field, "Inherited value: " + inherited.scrollbackSize(), () -> field.setText(""));
    }

    private static Integer scrollbackLines(JTextField field) {
        var text = field.getText().strip();
        if (text.isEmpty()) return null;
        try {
            int lines = Integer.parseInt(text);
            if (lines >= TerminalPreferences.MIN_SCROLLBACK_ROWS) return lines;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Scrollback lines must be a whole number of at least " + TerminalPreferences.MIN_SCROLLBACK_ROWS + ".");
    }

    private static int validatedPort(String text) {
        try {
            int port = Integer.parseInt(text.trim());
            if (port >= 1 && port <= 65_535) return port;
        } catch (NumberFormatException ignored) {
            // Both malformed numbers and out-of-range ports have the same recovery.
        }
        throw new IllegalArgumentException("Enter a port from 1 to 65535.");
    }

    private SavedServerAuthentication selectedAuthentication(JComboBox<SavedServerAuthentication> authenticationBox, EffectiveConnectionSettings effective) {
        SavedServerAuthentication selected = selectedNullable(authenticationBox);
        return selected == null ? effective.authentication() : selected;
    }

    private JPanel fileFieldPanel(JFrame frame, JTextField field) {
        JPanel panel = new JPanel(GuiLayouts.inlineField());
        JButton browseButton = new JButton("Browse");
        browseButton.addActionListener(event -> {
            JFileChooser chooser = new ResizableFileChooser();
            if (!field.getText()
                      .isBlank()) {
                final String selectedPathText = field.getText();
                final Path selectedPath = Path.of(selectedPathText);
                chooser.setSelectedFile(selectedPath.toFile());
            }
            if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
                final Path selectedPath = chooser.getSelectedFile()
                                                 .toPath();
                final String selectedPathText = selectedPath.toString();
                field.setText(selectedPathText);
                log.debug("File selected from configuration chooser path={}", selectedPath);
            }
        });
        panel.add(field, "growx");
        panel.add(browseButton);
        return panel;
    }
}
