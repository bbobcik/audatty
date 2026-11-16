package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.FontChoice;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.FontChooserDialog;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import com.google.inject.Inject;
import cz.auderis.audatty.app.InputSequenceCatalogEditor;
import cz.auderis.audatty.app.PortForwardingRuleLineCodec;
import cz.auderis.audatty.app.config.ConfigurationEditorContext;
import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import cz.auderis.audatty.app.config.ConfigurationTarget;
import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.app.gui.SettingsLabels;
import cz.auderis.audatty.settings.AntiIdleSettings;
import cz.auderis.audatty.settings.ConfigurationEditCapability;
import cz.auderis.audatty.settings.ConfigurationScope;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.settings.SshKeepaliveSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.audatty.settings.TerminalVisualPreferences;
import cz.auderis.audatty.terminal.swing.TerminalTheme;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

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
        model.beginDraft(new ConfigurationDraft.Group(group.name(), group.authenticationSettings(), group.terminalPreferences()), controller);
        model.registerTab("group.main", ignored -> groupMainPanel(group, model, "group.main"));
        model.registerTab("group.authentication", ignored -> groupAuthenticationPanel(frame, group, model, "group.authentication"));
        registerTerminalVisual(model, "group.visual", controller.canEditTerminalVisual(group),
                "Saved to this group in Audatty.", frame, group::terminalPreferences,
                () -> controller.ancestorTerminalPreferences(group));
        model.registerTab("group.shell", ignored -> terminalShellIntegrationPanel(group::terminalPreferences,
                controller.ancestorTerminalPreferences(group), model, "group.shell"));
        model.registerTab("group.timeout", ignored -> shellTimeoutPanel(group::terminalPreferences,
                controller.ancestorTerminalPreferences(group), model, "group.timeout"));
        var sequences = controller.inputSequences(frame);
        registerSequences(model, "group.sequences", sequences);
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
        model.beginDraft(new ConfigurationDraft.Profile(server.profile()), controller);
        model.registerTab("server.access", ignored -> serverAccessPanel(server, model, "server.access"));
        registerEffectiveSettings(model, server, controller);
        model.registerTab("server.connection", ignored -> serverConnectionPanel(server, model, "server.connection"));
        model.registerTab("server.authentication", ignored -> serverAuthenticationPanel(frame, server, controller, model, "server.authentication"));
        model.registerTab("server.network", ignored -> serverNetworkPanel(frame, server, controller, model, "server.network"));
        model.registerTab("server.shell", ignored -> serverShellIntegrationPanel(server, controller, model, "server.shell"));
        registerServerTimeout(model, "server.timeout", server, controller);
        model.registerTab("server.presentation", ignored -> serverPresentationPanel(server, model, "server.presentation"));
        registerServerTerminalVisual(model, "server.visual", frame, server, controller);
        var sequences = controller.inputSequences(frame);
        registerSequences(model, "server.sequences", sequences);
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
        model.beginDraft(new ConfigurationDraft.Profile(server.profile()), controller);
        model.registerReadOnlyTab("virtual-server.main", ignored -> new VirtualServerOverviewPanel(server.profile(), server.sourceId()));
        registerEffectiveSettings(model, server, controller);
        if (controller.canEditTerminalVisual(server)) {
            model.registerTab("virtual-server.presentation", ignored -> serverPresentationPanel(server, model, "virtual-server.presentation"));
        } else {
            model.registerReadOnlyTab("virtual-server.presentation", ignored -> new JLabel(server.profile().presentationTitle()));
        }
        registerServerTerminalVisual(model, "virtual-server.visual", frame, server, controller);
        if (controller.canEditTerminalVisual(server)) {
            registerServerTimeout(model, "virtual-server.timeout", server, controller);
        } else {
            model.registerReadOnlyTab("virtual-server.timeout", ignored -> new JLabel("This source has no writable Audatty overlay."));
        }
        var sequences = controller.inputSequences(frame);
        registerSequences(model, "virtual-server.sequences", sequences);
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, serverTarget(server), model);
        var editor = configurationPanelAssembler.assembleEditor(context);
        editor.addHeader(profileHeader(frame, server, controller, model));
        editor.setSequenceEditor(sequences);
        return editor;
    }

    private static void registerSequences(SwitchingConfigurationTabModel model, String id, InputSequenceCatalogEditor catalog) {
        model.registerReadOnlyTab(id, ignored -> catalog != null ? catalog
                : new JLabel("This configuration has no writable input sequence catalog."));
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
                return new ConfigurationDraft.Group(name, groupDraft.authentication(), groupDraft.terminal());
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
                return new ConfigurationDraft.Group(groupDraft.name(), authentication, groupDraft.terminal());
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

        JPanel panel = editorPanel("[left]16[0,grow,fill]");
        connectionField(panel, "Name", nameField, 340);
        connectionField(panel, "Host", hostField, 340);
        connectionField(panel, "Port", portField, 90);
        connectionField(panel, "Username", userField, 260);
        model.registerDraft(tabId, () -> {
            String name = nameField.getText().trim();
            String host = hostField.getText().trim();
            String user = userField.getText().trim();
            if (name.isEmpty()) throw new IllegalArgumentException("Enter a saved server name.");
            if (host.isEmpty()) throw new IllegalArgumentException("Enter a host name.");
            int port = validatedPort(portField.getText());
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), name, host, port, user,
                    old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(), old.terminalPreferences(),
                    old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules()));
        }, () -> {
            SavedServerProfile currentProfile = server.profile();
            nameField.setText(currentProfile.name());
            hostField.setText(currentProfile.host());
            portField.setText(Integer.toString(currentProfile.port()));
            userField.setText(currentProfile.username());
        }, nameField, hostField, portField, userField);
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
        JCheckBox keepaliveEnabledBox = new JCheckBox();
        keepaliveEnabledBox.setSelected(keepalive.enabled());
        JSpinner keepaliveIntervalSpinner = new JSpinner(new SpinnerNumberModel(keepalive.intervalSeconds(), 1, 86_400, 30));
        JTextArea forwardingRules = new JTextArea(6, 48);
        forwardingRules.setText(PortForwardingRuleLineCodec.format(server.profile()
                                                                         .portForwardingRules()));

        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        panel.add(new JLabel("SSH keepalive"), "");
        panel.add(keepaliveEnabledBox, "growx, wrap");
        panel.add(new JLabel("Keepalive interval seconds"), "");
        panel.add(keepaliveIntervalSpinner, "growx, wrap");
        panel.add(new JLabel("Forwarding rules"), "top");
        panel.add(new JScrollPane(forwardingRules), "growx, wrap");
        var syntax = new JTextArea("LOCAL ENABLED name bindHost bindPort targetHost targetPort\n"
                + "DYNAMIC ENABLED name bindHost bindPort");
        syntax.setEditable(false);
        syntax.setLineWrap(true);
        syntax.setWrapStyleWord(true);
        syntax.setOpaque(false);
        panel.add(syntax, "skip, growx, wmin 0, wrap");
        var sftp = new JButton("Open SFTP…");
        sftp.addActionListener(event -> controller.openSftpTransfer(frame, server));
        var route = new JButton("Open via Route…");
        route.addActionListener(event -> controller.reviewSshRoute(frame, server));
        panel.add(sftp, "skip, split 2, left, gaptop 10");
        panel.add(route, "left, wrap");
        model.registerDraft(tabId, () -> {
            var keepaliveSettings = new SshKeepaliveSettings(keepaliveEnabledBox.isSelected(),
                    spinnerValue(keepaliveIntervalSpinner, "Enter an SSH keepalive interval from 1 to 86400 seconds."));
            var rules = PortForwardingRuleLineCodec.parse(forwardingRules.getText());
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), old.name(), old.host(), old.port(),
                    old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(),
                    old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), keepaliveSettings, rules));
        }, () -> {
            SshKeepaliveSettings currentKeepalive = server.profile()
                                                          .keepaliveSettings();
            keepaliveEnabledBox.setSelected(currentKeepalive.enabled());
            keepaliveIntervalSpinner.setValue(currentKeepalive.intervalSeconds());
            forwardingRules.setText(PortForwardingRuleLineCodec.format(server.profile()
                                                                             .portForwardingRules()));
        }, keepaliveEnabledBox, (JSpinner.DefaultEditor) keepaliveIntervalSpinner.getEditor(), forwardingRules);
        return panel;
    }

    private JPanel serverShellIntegrationPanel(
            ServerConfigurationModel server,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        AntiIdleSettings antiIdle = server.profile()
                                          .antiIdleSettings();
        TerminalPreferences ancestor = controller.ancestorTerminalPreferences(server);
        JComboBox<PastePolicy> pasteBox = inheritedCombo(PastePolicy.values(), server.profile().terminalPreferences().pastePolicy(),
                ancestor.pastePolicy());
        JCheckBox enabledBox = new JCheckBox();
        enabledBox.setSelected(antiIdle.enabled());
        JSpinner intervalSpinner = new JSpinner(new SpinnerNumberModel(antiIdle.intervalSeconds(), 1, 86_400, 30));
        JTextField sequenceField = new JTextField(antiIdle.sequence(), 24);
        JTextField startupField = new JTextField(server.profile().startupCommand(), 24);

        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        addInheritedRow(panel, "Paste policy", pasteBox, "Inherited value: " + SettingsLabels.choice(ancestor.pastePolicy()), () -> pasteBox.setSelectedItem(null));
        var startup = new JLabel("Startup command");
        startup.setLabelFor(startupField);
        panel.add(startup);
        panel.add(startupField, "growx, wrap");
        panel.add(new JLabel("Shell anti-idle"), "");
        panel.add(enabledBox, "growx, wrap");
        panel.add(new JLabel("Interval seconds"), "");
        panel.add(intervalSpinner, "growx, wrap");
        panel.add(new JLabel("Sequence"), "");
        panel.add(sequenceField, "growx, wrap");
        panel.add(new JLabel("Note"), "");
        panel.add(new JLabel("Shell anti-idle sends text to the remote shell and is not SSH keepalive."), "growx, wrap");
        model.registerDraft(tabId, () -> {
            var pastePolicy = selectedNullable(pasteBox);
            var antiIdleSettings = new AntiIdleSettings(enabledBox.isSelected(),
                    spinnerValue(intervalSpinner, "Enter a shell anti-idle interval from 1 to 86400 seconds."),
                    sequenceField.getText());
            return draft -> draft.editProfile(old -> new SavedServerProfile(old.id(), old.name(), old.host(), old.port(),
                    old.username(), old.authentication(), old.privateKeyFile(), startupField.getText().trim(), old.presentationTitle(),
                    withPastePolicy(old.terminalPreferences(), pastePolicy), old.mcpAccessPreset(), antiIdleSettings,
                    old.keepaliveSettings(), old.portForwardingRules()));
        }, () -> {
            SavedServerProfile currentProfile = server.profile();
            AntiIdleSettings currentAntiIdle = currentProfile.antiIdleSettings();
            pasteBox.setSelectedItem(currentProfile.terminalPreferences()
                                                   .pastePolicy());
            enabledBox.setSelected(currentAntiIdle.enabled());
            intervalSpinner.setValue(currentAntiIdle.intervalSeconds());
            sequenceField.setText(currentAntiIdle.sequence());
            startupField.setText(currentProfile.startupCommand());
        }, pasteBox, enabledBox, (JSpinner.DefaultEditor) intervalSpinner.getEditor(), sequenceField, startupField);
        return panel;
    }

    private void registerServerTerminalVisual(SwitchingConfigurationTabModel model, String tabId, JFrame frame,
                                              ServerConfigurationModel server, MainWindowConfigurationController controller) {
        String owner = server.persisted() ? "Saved to this profile in Audatty."
                : "Saved to this profile’s Audatty overlay. OpenSSH fields are read-only.";
        registerTerminalVisual(model, tabId, controller.canEditTerminalVisual(server), owner,
                frame, () -> server.profile().terminalPreferences(), () -> controller.ancestorTerminalPreferences(server));
    }

    private void registerServerTimeout(SwitchingConfigurationTabModel model, String id,
                                       ServerConfigurationModel server, MainWindowConfigurationController controller) {
        model.registerTab(id, ignored -> shellTimeoutPanel(() -> server.profile().terminalPreferences(),
                controller.ancestorTerminalPreferences(server), model, id));
    }

    private JPanel shellTimeoutPanel(Supplier<InheritableTerminalPreferences> current, TerminalPreferences ancestor,
                                    SwitchingConfigurationTabModel model, String tab) {
        var inherit = new JCheckBox("Use inherited settings");
        var source = new JComboBox<>(ShellTimeoutSettings.Source.values());
        source.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                return super.getListCellRendererComponent(list,
                        value == ShellTimeoutSettings.Source.FIXED ? "Fixed estimate" : "From shell", index, selected, focused);
            }
        });
        var fixed = timeoutSeconds();
        var warning = timeoutSeconds();
        var automatic = new JComboBox<>(ShellTimeoutSettings.Hold.values());
        automatic.setRenderer(choiceRenderer(""));
        var duration = timeoutSeconds();
        var action = new JTextField(18);
        var sound = new JCheckBox("Play a sound when a background session needs attention");
        var detached = new JCheckBox("Protect tmux while disconnected");
        detached.setToolTipText("Install the tmux Timeout Companion and attach with audatty_tmux.");
        var panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        panel.add(inherit, "span, wrap");
        addTimeoutField(panel, "Timeout source", source);
        addTimeoutField(panel, "Fixed timeout (seconds)", fixed);
        addTimeoutField(panel, "Warn before expiry (seconds)", warning);
        addTimeoutField(panel, "Automatic hold", automatic);
        addTimeoutField(panel, "Hold duration (seconds)", duration);
        addTimeoutField(panel, "Bash hold function", action);
        action.setToolTipText("Use default for the built-in hold, or enter the name of a reviewed Bash function.");
        panel.add(sound, "span, wrap");
        panel.add(detached, "span, wrap");
        panel.add(new JLabel("Install the Shell Timeout snippet on the server after changing the hold duration or function."),
                "span, wmin 0, wrap");

        Runnable availability = () -> {
            boolean edit = !inherit.isSelected();
            source.setEnabled(edit);
            fixed.setEnabled(edit && source.getSelectedItem() == ShellTimeoutSettings.Source.FIXED);
            warning.setEnabled(edit);
            automatic.setEnabled(edit);
            duration.setEnabled(edit);
            action.setEnabled(edit);
            sound.setEnabled(edit);
            detached.setEnabled(edit);
        };
        var reload = (Runnable) () -> {
            var own = current.get().shellTimeout();
            var value = own == null ? ancestor.shellTimeout() : own;
            inherit.setSelected(own == null);
            source.setSelectedItem(value.source());
            fixed.setValue(value.fixedSeconds() > 0 ? value.fixedSeconds() : 300);
            warning.setValue(value.warningSeconds());
            automatic.setSelectedItem(value.hold());
            duration.setValue(value.holdSeconds());
            action.setText(value.action());
            sound.setSelected(value.backgroundSound());
            detached.setSelected(value.protectDetachedTmux());
            availability.run();
        };
        inherit.addActionListener(event -> availability.run());
        source.addActionListener(event -> availability.run());
        reload.run();
        model.registerDraft(tab, () -> {
            ShellTimeoutSettings value = null;
            if (!inherit.isSelected()) {
                var mode = (ShellTimeoutSettings.Source) source.getSelectedItem();
                value = new ShellTimeoutSettings(mode,
                        mode == ShellTimeoutSettings.Source.FIXED ? timeoutValue(fixed) : 0, timeoutValue(warning),
                        (ShellTimeoutSettings.Hold) automatic.getSelectedItem(), timeoutValue(duration),
                        action.getText().strip(), sound.isSelected(), detached.isSelected());
            }
            var override = value;
            return draft -> draft.editTerminal(terminal -> terminal.withShellTimeout(override));
        }, reload, inherit, source, (JSpinner.DefaultEditor) fixed.getEditor(), (JSpinner.DefaultEditor) warning.getEditor(),
                automatic, (JSpinner.DefaultEditor) duration.getEditor(), action, sound, detached);
        return panel;
    }

    private static JSpinner timeoutSeconds() {
        var spinner = new JSpinner(new SpinnerNumberModel(1, 1, ShellTimeoutSettings.MAX_SECONDS, 1));
        var field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
        watchProblem(field, () -> {
            try {
                return field.getFormatter().stringToValue(field.getText());
            } catch (java.text.ParseException invalid) {
                throw new IllegalArgumentException("Enter a duration from 1 to 86400 seconds.");
            }
        });
        return spinner;
    }

    private static int timeoutValue(JSpinner spinner) {
        return spinnerValue(spinner, "Enter a duration from 1 to 86400 seconds.");
    }

    private static void addTimeoutField(JPanel panel, String name, JComponent field) {
        var label = new JLabel(name);
        label.setLabelFor(field);
        panel.add(label);
        panel.add(field, "growx, wrap");
    }

    private void registerTerminalVisual(SwitchingConfigurationTabModel model, String tabId, boolean editable, String owner,
                                        JFrame frame, Supplier<InheritableTerminalPreferences> current,
                                        Supplier<TerminalPreferences> ancestor) {
        if (!editable) {
            model.registerReadOnlyTab(tabId, ignored -> {
                JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
                panel.add(new JLabel("Visual settings are unavailable because this target cannot be uniquely addressed."), "span");
                return panel;
            });
            return;
        }
        model.registerTab(tabId, ignored -> terminalVisualPanel(frame, owner, current, ancestor.get(), model, tabId));
    }

    private JPanel terminalVisualPanel(
            JFrame frame,
            String owner,
            Supplier<InheritableTerminalPreferences> current,
            TerminalPreferences ancestor,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        InheritableTerminalPreferences preferences = current.get();
        var fontField = new JTextField(18);
        var fontFaceField = new JTextField();
        fontField.setEditable(false);
        fontField.putClientProperty("JTextField.placeholderText", "Inherited (" + ancestor.fontFamily() + ")");
        JTextField fontSizeField = new JTextField(preferences.fontSize() == null ? "" : preferences.fontSize()
                                                                                                   .toString(), 8);
        Supplier<FontChoice> currentFont = () -> {
            String family = blankToNull(fontField.getText());
            String face = InheritableTerminalPreferences.resolveFontFace(
                    family, blankToNull(fontFaceField.getText()), ancestor.fontFace());
            Integer size = optionalIntegerOrNull(fontSizeField.getText());
            return new FontChoice(Objects.requireNonNullElse(family, ancestor.fontFamily()), face,
                    size != null && size > 0 ? size : ancestor.fontSize());
        };
        var fontRow = new JPanel(GuiLayouts.inlineField());
        var chooseFont = new JButton("Choose Font…");
        chooseFont.addActionListener(event -> {
            FontChoice selected = FontChooserDialog.choose(chooseFont, currentFont.get(), Font.PLAIN, 1, 999);
            if (selected != null) {
                fontField.setText(selected.family());
                fontFaceField.setText(nullToEmpty(selected.face()));
                fontSizeField.setText(Integer.toString(selected.size()));
            }
        });
        fontRow.add(fontField, "growx, wmin 0");
        fontRow.add(chooseFont);
        JComboBox<TerminalThemeName> themeBox = inheritedCombo(TerminalThemeName.values(), preferences.theme(), ancestor.theme());
        JComboBox<CursorStyle> cursorBox = inheritedCombo(CursorStyle.values(), preferences.cursorStyle(), ancestor.cursorStyle());
        JComboBox<FontRenderingMode> fontRenderingBox = inheritedCombo(
                FontRenderingMode.values(), preferences.fontRenderingMode(), ancestor.fontRenderingMode());
        JTextField scrollbackField = new JTextField(preferences.scrollbackSize() == null ? "" : preferences.scrollbackSize()
                                                                                                           .toString(), 8);
        JTextField borderColorField = new JTextField(nullToEmpty(preferences.borderColor()), 8);
        JTextField borderSizeField = new JTextField(preferences.borderSize() == null ? "" : preferences.borderSize()
                                                                                                       .toString(), 8);
        JTextField tintColorField = new JTextField(nullToEmpty(preferences.tintColor()), 8);
        JTextField tintStrengthField = new JTextField(preferences.tintStrength() == null ? "" : preferences.tintStrength()
                                                                                                           .toString(), 8);
        var fontSize = appearanceNumber(fontSizeField, 1, Integer.MAX_VALUE, "Font size must be a positive whole number.");
        var scrollback = appearanceNumber(scrollbackField, 0, Integer.MAX_VALUE, "Scrollback must be zero or a positive whole number.");
        var borderSize = appearanceNumber(borderSizeField, 0, Integer.MAX_VALUE, "Border size must be zero or a positive whole number.");
        var tintStrength = appearanceNumber(tintStrengthField, 0, 100, "Tint strength must be a whole number from 0 to 100.");
        JSlider tintStrengthSlider = new JSlider(0, 100, preferences.tintStrength() == null ? 0 : preferences.tintStrength());
        tintStrengthSlider.setMajorTickSpacing(50);
        tintStrengthSlider.setPaintTicks(true);
        tintStrengthSlider.setPaintLabels(true);
        TerminalVisualPreview visualPreview = new TerminalVisualPreview(ancestor, themeBox, fontRenderingBox,
                borderColorField, borderSizeField, tintColorField, tintStrengthField);
        tintStrengthSlider.addChangeListener(event -> {
            int value = tintStrengthSlider.getValue();
            if (!Integer.valueOf(value).equals(optionalIntegerOrNull(tintStrengthField.getText()))) {
                tintStrengthField.setText(Integer.toString(value));
            }
        });
        List<JTextField> previewFields = List.of(borderColorField, borderSizeField, tintColorField, tintStrengthField);
        previewFields.forEach(field -> field.getDocument()
                                            .addDocumentListener((SimpleDocumentListener) visualPreview::repaint));
        themeBox.addActionListener(event -> visualPreview.repaint());
        cursorBox.addActionListener(event -> visualPreview.repaint());
        fontRenderingBox.addActionListener(event -> visualPreview.repaint());
        tintStrengthField.getDocument()
                         .addDocumentListener((SimpleDocumentListener) () -> {
                             Integer value = optionalIntegerOrNull(tintStrengthField.getText());
                             if (value != null && value >= 0 && value <= 100 && tintStrengthSlider.getValue() != value) {
                                 tintStrengthSlider.setValue(value);
                             }
                             visualPreview.repaint();
                         });

        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        JLabel status = new JLabel(owner);
        panel.add(status, "span, wrap");
        JLabel effectiveFont = new JLabel();
        var fontGuidance = new JTextArea();
        fontGuidance.setEditable(false);
        fontGuidance.setOpaque(false);
        fontGuidance.setLineWrap(true);
        fontGuidance.setWrapStyleWord(true);
        fontGuidance.setFont(effectiveFont.getFont());
        Runnable updateEffectiveFont = () -> {
            FontChoice choice = currentFont.get();
            var resolved = FixedWidthFonts.resolve(choice);
            Font font = resolved.font();
            FontChoice displayed = resolved.guidance() == null ? choice
                    : new FontChoice(font.getFamily(Locale.ROOT), font.getFontName(Locale.ROOT), choice.size());
            effectiveFont.setText(displayed.family() + " · " + displayed.variantLabel() + " · " + displayed.size() + " pt");
            fontGuidance.setText(resolved.guidance());
            fontGuidance.setVisible(resolved.guidance() != null);
            visualPreview.setFont(font);
            visualPreview.repaint();
        };
        SimpleDocumentListener fontChanged = () -> SwingUtilities.invokeLater(updateEffectiveFont);
        fontField.getDocument().addDocumentListener(fontChanged);
        fontFaceField.getDocument().addDocumentListener(fontChanged);
        fontSizeField.getDocument().addDocumentListener(fontChanged);
        panel.add(new JLabel("Effective font"), "");
        panel.add(effectiveFont, "growx, wmin 0, wrap 2");
        panel.add(fontGuidance, "span, growx, wmin 0, hidemode 3, wrap");
        addInheritedRow(panel, "Font family", fontRow, fontField, "Inherited value: " + ancestor.fontFamily(), () -> {
            fontField.setText("");
            fontFaceField.setText("");
        });
        addInheritedRow(panel, "Font size", fontSizeField, "Ancestor value: " + ancestor.fontSize(), () -> fontSizeField.setText(""));
        addInheritedRow(panel, "Theme", themeBox, "Inherited value: " + SettingsLabels.choice(ancestor.theme()), () -> themeBox.setSelectedItem(null));
        addInheritedRow(panel, "Cursor", cursorBox, "Inherited value: " + SettingsLabels.choice(ancestor.cursorStyle()), () -> cursorBox.setSelectedItem(null));
        addInheritedRow(panel, "Font rendering", fontRenderingBox, "Inherited value: " + SettingsLabels.choice(ancestor.fontRenderingMode()), () -> fontRenderingBox.setSelectedItem(null));
        addInheritedRow(panel, "Scrollback", scrollbackField, "Ancestor value: " + ancestor.scrollbackSize(), () -> scrollbackField.setText(""));
        addInheritedRow(panel, "Border color", colorFieldPanel(frame, borderColorField), borderColorField,
                "Inherited value: " + colorLabel(ancestor.borderColor()), () -> borderColorField.setText(""));
        addInheritedRow(panel, "Border size", borderSizeField, "Ancestor value: " + valueLabel(ancestor.borderSize()), () -> borderSizeField.setText(""));
        addInheritedRow(panel, "Tint color", colorFieldPanel(frame, tintColorField), tintColorField,
                "Inherited value: " + colorLabel(ancestor.tintColor()), () -> tintColorField.setText(""));
        addInheritedRow(panel, "Tint strength", tintStrengthPanel(tintStrengthField, tintStrengthSlider), tintStrengthField,
                "Inherited value: " + valueLabel(ancestor.tintStrength()), () -> {
            tintStrengthSlider.setValue(0);
            tintStrengthField.setText("");
        });
        panel.add(new JLabel("Preview"), "");
        panel.add(visualPreview, "growx, h 96!, wrap 2");
        Runnable reload = () -> {
            InheritableTerminalPreferences saved = current.get();
            fontField.setText(nullToEmpty(saved.fontFamily()));
            fontFaceField.setText(nullToEmpty(saved.fontFace()));
            fontSizeField.setText(Objects.toString(saved.fontSize(), ""));
            themeBox.setSelectedItem(saved.theme());
            cursorBox.setSelectedItem(saved.cursorStyle());
            fontRenderingBox.setSelectedItem(saved.fontRenderingMode());
            scrollbackField.setText(Objects.toString(saved.scrollbackSize(), ""));
            borderColorField.setText(nullToEmpty(saved.borderColor()));
            borderSizeField.setText(Objects.toString(saved.borderSize(), ""));
            tintColorField.setText(nullToEmpty(saved.tintColor()));
            tintStrengthSlider.setValue(saved.tintStrength() == null ? 0 : saved.tintStrength());
            tintStrengthField.setText(Objects.toString(saved.tintStrength(), ""));
            updateEffectiveFont.run();
            status.setText(owner);
        };
        reload.run();
        model.registerDraft(tabId, () -> {
            var visual = new TerminalVisualPreferences(blankToNull(fontField.getText()), fontSize.get(),
                    selectedNullable(themeBox), selectedNullable(cursorBox), selectedNullable(fontRenderingBox),
                    scrollback.get(), blankToNull(borderColorField.getText()), borderSize.get(),
                    blankToNull(tintColorField.getText()), tintStrength.get(), blankToNull(fontFaceField.getText()));
            return draft -> draft.editTerminal(visual::applyTo);
        }, reload, fontField, fontFaceField, fontSizeField, themeBox, cursorBox, fontRenderingBox,
                scrollbackField, borderColorField, borderSizeField, tintColorField, tintStrengthField);
        return panel;
    }

    private JPanel terminalShellIntegrationPanel(
            Supplier<InheritableTerminalPreferences> current,
            TerminalPreferences ancestor,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JComboBox<PastePolicy> pasteBox = inheritedCombo(PastePolicy.values(), current.get().pastePolicy(), ancestor.pastePolicy());
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        addInheritedRow(panel, "Paste policy", pasteBox, "Inherited value: " + SettingsLabels.choice(ancestor.pastePolicy()), () -> pasteBox.setSelectedItem(null));
        model.registerDraft(tabId, () -> {
            var policy = selectedNullable(pasteBox);
            return draft -> draft.editTerminal(terminal -> withPastePolicy(terminal, policy));
        }, () -> pasteBox.setSelectedItem(current.get().pastePolicy()), pasteBox);
        return panel;
    }

    private JPanel editorPanel(String columns) {
        var panel = new JPanel(GuiLayouts.settingsForm(columns));
        panel.setOpaque(false);
        return panel;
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

    private static int spinnerValue(JSpinner spinner, String recovery) {
        var field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
        if (field.isEditValid()) {
            try {
                return ((Number) field.getFormatter().stringToValue(field.getText())).intValue();
            } catch (java.text.ParseException ignored) {
                // Keep the invalid text available for correction.
            }
        }
        throw new IllegalArgumentException(recovery);
    }

    private static InheritableTerminalPreferences withPastePolicy(InheritableTerminalPreferences p, PastePolicy policy) {
        return new InheritableTerminalPreferences(p.fontFamily(), p.fontSize(), p.theme(), p.cursorStyle(),
                p.fontRenderingMode(), p.scrollbackSize(), policy, p.borderColor(), p.borderSize(), p.tintColor(),
                p.tintStrength(), p.parserPluginId(), p.fontFace(), p.shellTimeout());
    }

    private static <T> JComboBox<T> inheritedCombo(T[] values, T selected, T inherited) {
        var comboBox = new JComboBox<>(values);
        comboBox.setRenderer(choiceRenderer("Inherited (" + SettingsLabels.choice(inherited) + ")"));
        comboBox.setSelectedItem(selected);
        return comboBox;
    }

    private static DefaultListCellRenderer choiceRenderer(String emptyLabel) {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean cellHasFocus) {
                putClientProperty("html.disable", true);
                return super.getListCellRendererComponent(list, value == null ? emptyLabel : SettingsLabels.choice(value),
                        index, selected, cellHasFocus);
            }
        };
    }

    @SuppressWarnings("unchecked")
    private <T> T selectedNullable(JComboBox<T> comboBox) {
        return (T) comboBox.getSelectedItem();
    }

    private SavedServerAuthentication selectedAuthentication(JComboBox<SavedServerAuthentication> authenticationBox, EffectiveConnectionSettings effective) {
        SavedServerAuthentication selected = selectedNullable(authenticationBox);
        return selected == null ? effective.authentication() : selected;
    }

    private void addInheritedRow(JPanel panel, String label, JComponent component, String tooltip, Runnable clearAction) {
        addInheritedRow(panel, label, component, component, tooltip, clearAction);
    }

    private void addInheritedRow(JPanel panel, String label, JComponent component, JComponent input, String tooltip, Runnable clearAction) {
        JButton inheritButton = new JButton("Use inherited");
        inheritButton.setToolTipText("Use inherited value · " + tooltip);
        inheritButton.getAccessibleContext().setAccessibleName("Use inherited " + label);
        inheritButton.addActionListener(event -> clearAction.run());
        switch (input) {
            case JTextField field -> {
                Runnable refresh = () -> inheritButton.setEnabled(!field.getText().isBlank());
                field.getDocument().addDocumentListener((SimpleDocumentListener) refresh::run);
                refresh.run();
            }
            case JComboBox<?> box -> {
                box.addActionListener(event -> inheritButton.setEnabled(box.getSelectedItem() != null));
                inheritButton.setEnabled(box.getSelectedItem() != null);
            }
            default -> throw new IllegalArgumentException("Unsupported inherited field " + input.getClass().getSimpleName());
        }
        var caption = new JLabel(label);
        caption.setLabelFor(input);
        panel.add(caption);
        panel.add(component, "growx, wmin 0");
        panel.add(inheritButton, "wrap");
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

    private JPanel colorFieldPanel(JFrame frame, JTextField field) {
        JPanel panel = new JPanel(GuiLayouts.inlineField());
        JButton chooseButton = new JButton("Choose");
        chooseButton.addActionListener(event -> {
            Color initial = parseColor(field.getText()).orElse(Color.BLACK);
            Color selected = ResizableOptionPane.chooseColor(frame, "Terminal Color", initial);
            if (selected != null) {
                field.setText(toHex(selected));
                log.debug("Color selected value={}", field.getText());
            }
        });
        panel.add(field, "growx");
        panel.add(chooseButton);
        return panel;
    }

    private JPanel tintStrengthPanel(JTextField field, JSlider slider) {
        JPanel panel = new JPanel(new MigLayout("insets 0, fillx", "[][grow]", ""));
        field.setColumns(4);
        panel.add(field, "");
        panel.add(slider, "growx");
        return panel;
    }

    private Integer optionalInteger(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : Integer.parseInt(value);
    }

    private Supplier<Integer> appearanceNumber(JTextField field, int minimum, int maximum, String recovery) {
        Supplier<Integer> parse = () -> {
            if (field.getText().isBlank()) return null;
            Integer number = optionalIntegerOrNull(field.getText());
            if (number == null || number < minimum || number > maximum) {
                throw new IllegalArgumentException(recovery);
            }
            return number;
        };
        watchProblem(field, parse);
        return parse;
    }

    private static void watchProblem(JTextField field, Supplier<?> parse) {
        Runnable refresh = () -> {
            String problem = null;
            try {
                parse.get();
            } catch (IllegalArgumentException invalid) {
                problem = invalid.getMessage();
            }
            field.putClientProperty("JComponent.outline", problem == null ? null : "error");
            field.setToolTipText(problem);
            field.getAccessibleContext().setAccessibleDescription(problem);
        };
        field.getDocument().addDocumentListener((SimpleDocumentListener) refresh::run);
        refresh.run();
    }

    private Integer optionalIntegerOrNull(String text) {
        try {
            return optionalInteger(text);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private String blankToNull(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : value;
    }

    private String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private Optional<Color> parseColor(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(Color.decode(text));
    }

    private String toHex(Color color) {
        return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
    }

    private String colorLabel(String color) {
        return color == null ? "none" : color;
    }

    private String valueLabel(Integer value) {
        return value == null ? "none" : value.toString();
    }

    @FunctionalInterface
    interface SimpleDocumentListener extends DocumentListener {
        @Override
        default void insertUpdate(DocumentEvent event) {
            update();
        }

        void update();

        @Override
        default void removeUpdate(DocumentEvent event) {
            update();
        }

        @Override
        default void changedUpdate(DocumentEvent event) {
            update();
        }
    }

    private final class TerminalVisualPreview extends JComponent {
        private static final long serialVersionUID = 1L;
        private final transient TerminalPreferences ancestor;
        private final transient JComboBox<TerminalThemeName> themeBox;
        private final transient JComboBox<FontRenderingMode> fontRenderingBox;
        private final transient JTextField borderColorField;
        private final transient JTextField borderSizeField;
        private final transient JTextField tintColorField;
        private final transient JTextField tintStrengthField;
        private final Color[] sampleColors = { Color.WHITE, Color.BLACK, new Color(25, 80, 180), new Color(180, 40, 40), new Color(40, 140, 80), new Color(230, 190, 50), new Color(130, 80, 170), new Color(50, 160, 170), new Color(130, 130, 130) };

        private TerminalVisualPreview(
                TerminalPreferences ancestor,
                JComboBox<TerminalThemeName> themeBox,
                JComboBox<FontRenderingMode> fontRenderingBox,
                JTextField borderColorField,
                JTextField borderSizeField,
                JTextField tintColorField,
                JTextField tintStrengthField
        ) {
            this.ancestor = ancestor;
            this.themeBox = themeBox;
            this.fontRenderingBox = fontRenderingBox;
            this.borderColorField = borderColorField;
            this.borderSizeField = borderSizeField;
            this.tintColorField = tintColorField;
            this.tintStrengthField = tintStrengthField;
            setPreferredSize(new Dimension(240, 96));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D graphics2d = (Graphics2D) graphics.create();
            try {
                TerminalThemeName themeName = selectedNullable(themeBox);
                if (themeName == null) {
                    themeName = ancestor.theme();
                }
                TerminalTheme theme = themeName == TerminalThemeName.LIGHT ? TerminalTheme.light() : TerminalTheme.dark();
                FontRenderingMode fontRenderingMode = selectedNullable(fontRenderingBox);
                if (fontRenderingMode == null) {
                    fontRenderingMode = ancestor.fontRenderingMode();
                }
                Font font = getFont();
                Color borderColor = parseColor(borderColorField.getText()).or(() -> parseColor(ancestor.borderColor()))
                                                                          .orElse(null);
                int borderSize = Optional.ofNullable(optionalIntegerOrNull(borderSizeField.getText()))
                                         .orElse(Optional.ofNullable(ancestor.borderSize())
                                                         .orElse(0));
                if (borderColor == null) {
                    borderSize = 0;
                }
                Color tint = parseColor(tintColorField.getText()).or(() -> parseColor(ancestor.tintColor()))
                                                                 .orElse(null);
                int strength = Optional.ofNullable(optionalIntegerOrNull(tintStrengthField.getText()))
                                       .orElse(Optional.ofNullable(ancestor.tintStrength())
                                                       .orElse(0));
                final int clampedStrength = Math.clamp(strength, 0, 100);
                final long roundedAlpha = Math.round(90.0 * clampedStrength / 100.0);
                int alpha = Math.clamp((int) roundedAlpha, 0, 90);

                graphics2d.setColor(theme.background());
                graphics2d.fillRect(0, 0, getWidth(), getHeight());
                if (borderSize > 0) {
                    graphics2d.setColor(borderColor);
                    graphics2d.fillRect(0, 0, getWidth(), borderSize);
                    final int bottomBorderY = Math.max(0, getHeight() - borderSize);
                    graphics2d.fillRect(0, bottomBorderY, getWidth(), borderSize);
                    graphics2d.fillRect(0, 0, borderSize, getHeight());
                    final int rightBorderX = Math.max(0, getWidth() - borderSize);
                    graphics2d.fillRect(rightBorderX, 0, borderSize, getHeight());
                }

                int innerX = borderSize + 6;
                int innerY = borderSize + 6;
                final int preferredInnerWidth = getWidth() - borderSize * 2 - 12;
                int innerWidth = Math.max(1, preferredInnerWidth);
                final int preferredInnerHeight = getHeight() - borderSize * 2 - 12;
                int innerHeight = Math.max(1, preferredInnerHeight);
                int gap = 3;
                final int minimumGridWidth = Math.max(42, innerWidth / 3);
                int gridWidth = Math.min(78, minimumGridWidth);
                int cellWidth = Math.max(1, (gridWidth - gap * 4) / 3);
                int cellHeight = Math.max(1, (innerHeight - gap * 4) / 3);
                for (int index = 0; index < sampleColors.length; index++) {
                    int column = index % 3;
                    int row = index / 3;
                    int x = innerX + gap + column * (cellWidth + gap);
                    int y = innerY + gap + row * (cellHeight + gap);
                    graphics2d.setColor(sampleColors[index]);
                    graphics2d.fillRect(x, y, cellWidth, cellHeight);
                    if (tint != null && alpha > 0) {
                        final int tintRed = tint.getRed();
                        final int tintGreen = tint.getGreen();
                        final int tintBlue = tint.getBlue();
                        final Color tintedCellColor = new Color(tintRed, tintGreen, tintBlue, alpha);
                        graphics2d.setColor(tintedCellColor);
                        graphics2d.fillRect(x, y, cellWidth, cellHeight);
                    }
                    graphics2d.setColor(new Color(80, 80, 80));
                    graphics2d.drawRect(x, y, cellWidth, cellHeight);
                }

                int textX = innerX + gridWidth + 12;
                final int previewFontSize = Math.clamp(font.getSize(), 9, 22);
                graphics2d.setFont(font.deriveFont((float) previewFontSize));
                applyFontRendering(graphics2d, fontRenderingMode);
                graphics2d.setColor(theme.foreground());
                graphics2d.drawString("user@prod:~$ tail -f app.log", textX, innerY + 22);
                graphics2d.drawString("WARN deploy window active", textX, innerY + 44);
                graphics2d.drawString("OK   service healthy", textX, innerY + 66);
                if (tint != null && alpha > 0) {
                    final int tintRed = tint.getRed();
                    final int tintGreen = tint.getGreen();
                    final int tintBlue = tint.getBlue();
                    final Color overlayColor = new Color(tintRed, tintGreen, tintBlue, alpha);
                    graphics2d.setColor(overlayColor);
                    final int overlayWidth = Math.max(0, getWidth() - borderSize * 2);
                    final int overlayHeight = Math.max(0, getHeight() - borderSize * 2);
                    graphics2d.fillRect(borderSize, borderSize, overlayWidth, overlayHeight);
                }
            } finally {
                graphics2d.dispose();
            }
        }

        private void applyFontRendering(Graphics2D graphics, FontRenderingMode fontRenderingMode) {
            switch (fontRenderingMode) {
                case NORMAL -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
                case ANTIALIAS -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                case CLEAR_TYPE -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            }
        }
    }
}
