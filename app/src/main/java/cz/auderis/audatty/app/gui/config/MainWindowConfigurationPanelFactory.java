package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import com.google.inject.Inject;
import cz.auderis.audatty.app.PortForwardingRuleLineCodec;
import cz.auderis.audatty.app.config.ConfigurationEditorContext;
import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import cz.auderis.audatty.app.config.ConfigurationTarget;
import cz.auderis.audatty.app.gui.GuiLayouts;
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
import cz.auderis.audatty.settings.PortForwardingRule;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SshKeepaliveSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.audatty.settings.TerminalVisualPreferences;
import cz.auderis.audatty.terminal.swing.TerminalTheme;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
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
        model.registerTab("group.main", ignored -> groupMainPanel(frame, group, controller, model, "group.main"));
        model.registerTab("group.authentication", ignored -> groupAuthenticationPanel(frame, group, controller, model, "group.authentication"));
        registerTerminalVisual(model, "group.visual", controller.canEditTerminalVisual(group),
                "Saved to this group in Audatty.", frame, group::terminalPreferences,
                () -> controller.ancestorTerminalPreferences(group), visual -> controller.saveTerminalVisual(frame, group, visual));
        model.registerTab("group.shell", ignored -> groupShellIntegrationPanel(frame, group, controller, model, "group.shell"));
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, groupTarget(group), model);
        return configurationPanelAssembler.assembleEditor(context);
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
        model.registerTab("server.main", ignored -> serverMainPanel(frame, server, controller, model, "server.main"));
        model.registerReadOnlyTab("server.effective", ignored -> new EffectiveSettingsPanel(() -> controller.explainEffectiveSettings(server)));
        model.registerTab("server.connection", ignored -> serverConnectionPanel(frame, server, controller, model, "server.connection"));
        model.registerTab("server.authentication", ignored -> serverAuthenticationPanel(frame, server, controller, model, "server.authentication"));
        model.registerTab("server.network", ignored -> serverNetworkPanel(frame, server, controller, model, "server.network"));
        model.registerTab("server.shell", ignored -> serverShellIntegrationPanel(frame, server, controller, model, "server.shell"));
        model.registerTab("server.presentation", ignored -> serverPresentationPanel(frame, server, controller, model, "server.presentation"));
        registerServerTerminalVisual(model, "server.visual", frame, server, controller);
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, serverTarget(server), model);
        return configurationPanelAssembler.assembleEditor(context);
    }

    /**
     * Builds a tabbed editor for Audatty-owned overlays on a virtual server.
     */
    public JComponent virtualServerPanel(JFrame frame, ServerConfigurationModel server, MainWindowConfigurationController controller) {
        SwitchingConfigurationTabModel model = new SwitchingConfigurationTabModel();
        model.registerTab("virtual-server.main", ignored -> new VirtualServerOverviewPanel(server.profile(), server.sourceId(), () -> controller.openSession(frame, server)));
        model.registerReadOnlyTab("server.effective", ignored -> new EffectiveSettingsPanel(() -> controller.explainEffectiveSettings(server)));
        model.registerTab("virtual-server.presentation", ignored -> serverPresentationPanel(frame, server, controller, model, "virtual-server.presentation"));
        registerServerTerminalVisual(model, "virtual-server.visual", frame, server, controller);
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, serverTarget(server), model);
        return configurationPanelAssembler.assembleEditor(context);
    }

    private ConfigurationTarget groupTarget(GroupConfigurationModel group) {
        return new ConfigurationTarget(
                ConfigurationScope.INTERNAL_GROUP,
                "internal",
                group.id(),
                group.name(),
                Set.of(ConfigurationEditCapability.GROUP_SETTINGS, ConfigurationEditCapability.AUDATTY_OVERLAY_SETTINGS));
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
            JFrame frame,
            GroupConfigurationModel group,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JTextField nameField = new JTextField(group.name(), 30);
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        panel.add(new JLabel("Group name"), "");
        panel.add(nameField, "growx, wrap");
        model.registerSaveAction(tabId, () -> {
            String name = nameField.getText()
                                   .trim();
            if (name.isEmpty()) {
                log.warn("Connection group save rejected: name is blank groupId={}", group.id());
                ResizableOptionPane.showMessageDialog(frame, "Group name is required.", "Validation Error", JOptionPane.ERROR_MESSAGE);
                return;
            }
            group.name(name);
            controller.selectedNodeChanged();
            log.info("Connection group saved groupId={} name={}", group.id(), group.name());
            controller.saveSettings(frame);
        });
        model.registerRevertAction(tabId, () -> nameField.setText(group.name()));
        return panel;
    }

    private JPanel groupAuthenticationPanel(
            JFrame frame,
            GroupConfigurationModel group,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JComboBox<SavedServerAuthentication> authenticationBox = nullableCombo(SavedServerAuthentication.values(), group.authenticationSettings()
                                                                                                                        .authentication());
        JTextField keyField = new JTextField(group.authenticationSettings()
                                                  .privateKeyFile(), 18);
        JPanel keyPanel = fileFieldPanel(frame, keyField);
        authenticationBox.addActionListener(event -> keyPanel.setVisible(authenticationBox.getSelectedItem() == SavedServerAuthentication.PUBLIC_KEY));
        keyPanel.setVisible(authenticationBox.getSelectedItem() == SavedServerAuthentication.PUBLIC_KEY);
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        addInheritedRow(panel, "Authentication", authenticationBox, "Application default: PASSWORD", () -> authenticationBox.setSelectedItem(null));
        addInheritedRow(panel, "Private key file", keyPanel, "Application default: none", () -> keyField.setText(""));
        model.registerSaveAction(tabId, () -> {
            final SavedServerAuthentication authentication = selectedNullable(authenticationBox);
            final String privateKeyFile = keyField.getText()
                                                  .trim();
            group.authenticationSettings(new InheritableAuthenticationSettings(authentication, privateKeyFile));
            log.info("Connection group authentication settings saved groupId={} authentication={}", group.id(), group.authenticationSettings()
                                                                                                                     .authentication());
            controller.saveSettings(frame);
        });
        model.registerRevertAction(tabId, () -> {
            authenticationBox.setSelectedItem(group.authenticationSettings()
                                                   .authentication());
            keyField.setText(group.authenticationSettings()
                                  .privateKeyFile());
            keyPanel.setVisible(authenticationBox.getSelectedItem() == SavedServerAuthentication.PUBLIC_KEY);
        });
        return panel;
    }

    private JPanel groupShellIntegrationPanel(
            JFrame frame,
            GroupConfigurationModel group,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        return terminalShellIntegrationPanel(
                frame,
                group::terminalPreferences,
                controller.ancestorTerminalPreferences(group),
                preferences -> group.terminalPreferences(preferences),
                controller,
                model,
                tabId);
    }

    private JPanel serverMainPanel(
            JFrame frame,
            ServerConfigurationModel server,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JComboBox<McpAccessPreset> mcpAccessPreset = new JComboBox<>(McpAccessPreset.values());
        mcpAccessPreset.setSelectedItem(server.profile()
                                              .mcpAccessPreset());
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        panel.add(new JLabel("Saved server"), "");
        final SavedServerProfile profile = server.profile();
        panel.add(new JLabel(profile.name()), "growx, wrap");
        panel.add(new JLabel("Endpoint"), "");
        final String endpoint = profile.username() + "@" + profile.host() + ":" + profile.port();
        panel.add(new JLabel(endpoint), "growx, wrap");
        panel.add(new JLabel("MCP access"), "");
        panel.add(mcpAccessPreset, "growx, wrap");
        JButton connectButton = new JButton("Open Session");
        connectButton.addActionListener(event -> controller.openSession(frame, server));
        JButton sftpButton = new JButton("SFTP Transfer");
        sftpButton.addActionListener(event -> controller.openSftpTransfer(frame, server));
        JButton enrollmentButton = new JButton("SSH Key Enrollment…");
        enrollmentButton.addActionListener(event -> controller.reviewKeyEnrollment(frame, server));
        JButton routeButton = new JButton("Open via Route…");
        routeButton.addActionListener(event -> controller.reviewSshRoute(frame, server));
        model.registerSaveAction(tabId, () -> {
            SavedServerProfile old = server.profile();
            final McpAccessPreset selectedAccessPreset = (McpAccessPreset) mcpAccessPreset.getSelectedItem();
            server.profile(new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(), old.terminalPreferences(), selectedAccessPreset, old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules()));
            log.info("Saved server main settings saved serverId={} name={} mcpAccessPreset={}", server.profile()
                                                                                                      .id(), server.profile()
                                                                                                                   .name(), server.profile()
                                                                                                                                  .mcpAccessPreset());
            controller.saveSettings(frame);
        });
        model.registerRevertAction(tabId, () -> mcpAccessPreset.setSelectedItem(server.profile()
                                                                                      .mcpAccessPreset()));
        panel.add(connectButton, "skip, split 2, right");
        panel.add(sftpButton, "right, wrap");
        panel.add(routeButton, "skip, split 2, right");
        panel.add(enrollmentButton, "right");
        return panel;
    }

    private JPanel serverPresentationPanel(
            JFrame frame,
            ServerConfigurationModel server,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JTextField presentationTitleField = new JTextField(server.profile()
                                                                 .presentationTitle(), 30);
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        panel.add(new JLabel("Presentation title"), "");
        panel.add(presentationTitleField, "growx, wrap");
        model.registerSaveAction(tabId, () -> {
            SavedServerProfile old = server.profile();
            final String presentationTitle = presentationTitleField.getText()
                                                                   .trim();
            server.profile(new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), presentationTitle, old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules()));
            log.info("Saved server presentation settings saved serverId={} name={} hasTitle={}", server.profile()
                                                                                                       .id(), server.profile()
                                                                                                                    .name(), !server.profile()
                                                                                                                                    .presentationTitle()
                                                                                                                                    .isBlank());
            controller.saveSettings(frame);
        });
        model.registerRevertAction(tabId, () -> presentationTitleField.setText(server.profile()
                                                                                     .presentationTitle()));
        return panel;
    }

    private JPanel serverConnectionPanel(
            JFrame frame,
            ServerConfigurationModel server,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        SavedServerProfile profile = server.profile();
        JTextField nameField = new JTextField(profile.name(), 24);
        JTextField hostField = new JTextField(profile.host(), 24);
        final String initialPortText = Integer.toString(profile.port());
        JTextField portField = new JTextField(initialPortText, 8);
        JTextField userField = new JTextField(profile.username(), 24);
        JTextField startupField = new JTextField(profile.startupCommand(), 24);

        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        panel.add(new JLabel("Name"), "");
        panel.add(nameField, "growx, wrap");
        panel.add(new JLabel("Host"), "");
        panel.add(hostField, "growx, wrap");
        panel.add(new JLabel("Port"), "");
        panel.add(portField, "growx, wrap");
        panel.add(new JLabel("Username"), "");
        panel.add(userField, "growx, wrap");
        panel.add(new JLabel("Startup command"), "");
        panel.add(startupField, "growx, wrap");
        model.registerSaveAction(tabId, () -> {
            try {
                final String name = nameField.getText()
                                             .trim();
                final String host = hostField.getText()
                                             .trim();
                final String portText = portField.getText()
                                                 .trim();
                final int port = Integer.parseInt(portText);
                final String username = userField.getText()
                                                 .trim();
                final String startupCommand = startupField.getText()
                                                          .trim();
                server.profile(new SavedServerProfile(profile.id(), name, host, port, username, profile.authentication(), profile.privateKeyFile(), startupCommand, profile.presentationTitle(), profile.terminalPreferences(), profile.mcpAccessPreset(), profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules()));
                controller.selectedNodeChanged();
                log.info("Saved server connection settings saved serverId={} name={} host={} port={} username={}", server.profile()
                                                                                                                         .id(), server.profile()
                                                                                                                                      .name(), server.profile()
                                                                                                                                                     .host(), server.profile()
                                                                                                                                                                    .port(), server.profile()
                                                                                                                                                                                   .username());
                controller.saveSettings(frame);
                controller.refreshCurrentWorkspace(frame);
            } catch (RuntimeException exception) {
                log.warn("Saved server connection settings validation failed serverId={}", profile.id(), exception);
                final String errorMessage = exception.getMessage();
                ResizableOptionPane.showMessageDialog(frame, errorMessage, "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        model.registerRevertAction(tabId, () -> {
            SavedServerProfile currentProfile = server.profile();
            nameField.setText(currentProfile.name());
            hostField.setText(currentProfile.host());
            portField.setText(Integer.toString(currentProfile.port()));
            userField.setText(currentProfile.username());
            startupField.setText(currentProfile.startupCommand());
        });
        return panel;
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
        JComboBox<SavedServerAuthentication> authenticationBox = nullableCombo(SavedServerAuthentication.values(), profile.authentication());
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
        addInheritedRow(panel, "Authentication", authenticationBox, "Ancestor value: " + ancestor.authentication(), () -> {
            authenticationBox.setSelectedItem(null);
            updateVisibility.run();
        });
        addInheritedRow(panel, "Private key file", keyPanel, ancestor.privateKeyFile()
                                                                     .isBlank() ? "Ancestor value: none" : "Ancestor value: " + ancestor.privateKeyFile(), () -> keyField.setText(""));
        model.registerSaveAction(tabId, () -> {
            try {
                SavedServerProfile old = server.profile();
                final SavedServerAuthentication authentication = selectedNullable(authenticationBox);
                final String privateKeyFile = keyField.getText()
                                                      .trim();
                server.profile(new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), authentication, privateKeyFile, old.startupCommand(), old.presentationTitle(), old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules()));
                controller.selectedNodeChanged();
                log.info("Saved server authentication settings saved serverId={} name={} authentication={}", server.profile()
                                                                                                                   .id(), server.profile()
                                                                                                                                .name(), server.profile()
                                                                                                                                               .authentication());
                controller.saveSettings(frame);
                controller.refreshCurrentWorkspace(frame);
            } catch (RuntimeException exception) {
                log.warn("Saved server authentication settings validation failed serverId={}", profile.id(), exception);
                final String errorMessage = exception.getMessage();
                ResizableOptionPane.showMessageDialog(frame, errorMessage, "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        model.registerRevertAction(tabId, () -> {
            SavedServerProfile currentProfile = server.profile();
            authenticationBox.setSelectedItem(currentProfile.authentication());
            keyField.setText(currentProfile.privateKeyFile());
            updateVisibility.run();
        });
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
        panel.add(new JLabel("Note"), "");
        panel.add(new JLabel("Forwarding syntax: LOCAL ENABLED name bindHost bindPort targetHost targetPort; DYNAMIC ENABLED name bindHost bindPort."), "growx, wrap");
        model.registerSaveAction(tabId, () -> {
            try {
                SavedServerProfile old = server.profile();
                final boolean keepaliveEnabled = keepaliveEnabledBox.isSelected();
                final Number keepaliveIntervalValue = (Number) keepaliveIntervalSpinner.getValue();
                final int keepaliveIntervalSeconds = keepaliveIntervalValue.intValue();
                final SshKeepaliveSettings keepaliveSettings = new SshKeepaliveSettings(keepaliveEnabled, keepaliveIntervalSeconds);
                final String forwardingRuleText = forwardingRules.getText();
                final List<PortForwardingRule> portForwardingRules = PortForwardingRuleLineCodec.parse(forwardingRuleText);
                server.profile(new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(), old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), keepaliveSettings, portForwardingRules));
                log.info("Saved server network settings saved serverId={} name={} keepaliveEnabled={} forwardingRuleCount={}", server.profile()
                                                                                                                                     .id(), server.profile()
                                                                                                                                                  .name(), server.profile()
                                                                                                                                                                 .keepaliveSettings()
                                                                                                                                                                 .enabled(), server.profile()
                                                                                                                                                                                   .portForwardingRules()
                                                                                                                                                                                   .size());
                controller.saveSettings(frame);
            } catch (RuntimeException exception) {
                log.warn("Saved server network settings validation failed serverId={}", server.profile()
                                                                                              .id(), exception);
                final String errorMessage = exception.getMessage();
                ResizableOptionPane.showMessageDialog(frame, errorMessage, "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        model.registerRevertAction(tabId, () -> {
            SshKeepaliveSettings currentKeepalive = server.profile()
                                                          .keepaliveSettings();
            keepaliveEnabledBox.setSelected(currentKeepalive.enabled());
            keepaliveIntervalSpinner.setValue(currentKeepalive.intervalSeconds());
            forwardingRules.setText(PortForwardingRuleLineCodec.format(server.profile()
                                                                             .portForwardingRules()));
        });
        return panel;
    }

    private JPanel serverShellIntegrationPanel(
            JFrame frame,
            ServerConfigurationModel server,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        AntiIdleSettings antiIdle = server.profile()
                                          .antiIdleSettings();
        JComboBox<PastePolicy> pasteBox = nullableCombo(PastePolicy.values(), server.profile()
                                                                                    .terminalPreferences()
                                                                                    .pastePolicy());
        TerminalPreferences ancestor = controller.ancestorTerminalPreferences(server);
        JCheckBox enabledBox = new JCheckBox();
        enabledBox.setSelected(antiIdle.enabled());
        JSpinner intervalSpinner = new JSpinner(new SpinnerNumberModel(antiIdle.intervalSeconds(), 1, 86_400, 30));
        JTextField sequenceField = new JTextField(antiIdle.sequence(), 24);

        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
        addInheritedRow(panel, "Paste policy", pasteBox, "Ancestor value: " + ancestor.pastePolicy(), () -> pasteBox.setSelectedItem(null));
        panel.add(new JLabel("Shell anti-idle"), "");
        panel.add(enabledBox, "growx, wrap");
        panel.add(new JLabel("Interval seconds"), "");
        panel.add(intervalSpinner, "growx, wrap");
        panel.add(new JLabel("Sequence"), "");
        panel.add(sequenceField, "growx, wrap");
        panel.add(new JLabel("Note"), "");
        panel.add(new JLabel("Shell anti-idle sends text to the remote shell and is not SSH keepalive."), "growx, wrap");
        model.registerSaveAction(tabId, () -> {
            SavedServerProfile old = server.profile();
            InheritableTerminalPreferences oldPreferences = old.terminalPreferences();
            final PastePolicy pastePolicy = selectedNullable(pasteBox);
            InheritableTerminalPreferences updatedPreferences = new InheritableTerminalPreferences(oldPreferences.fontFamily(), oldPreferences.fontSize(), oldPreferences.theme(), oldPreferences.cursorStyle(), oldPreferences.fontRenderingMode(), oldPreferences.scrollbackSize(), pastePolicy, oldPreferences.borderColor(), oldPreferences.borderSize(), oldPreferences.tintColor(), oldPreferences.tintStrength(), oldPreferences.parserPluginId());
            final boolean antiIdleEnabled = enabledBox.isSelected();
            final Number intervalValue = (Number) intervalSpinner.getValue();
            final int intervalSeconds = intervalValue.intValue();
            final String antiIdleSequence = sequenceField.getText();
            final AntiIdleSettings antiIdleSettings = new AntiIdleSettings(antiIdleEnabled, intervalSeconds, antiIdleSequence);
            server.profile(new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(), updatedPreferences, old.mcpAccessPreset(), antiIdleSettings, old.keepaliveSettings(), old.portForwardingRules()));
            log.info("Saved server shell integration settings saved serverId={} name={} antiIdleEnabled={} pastePolicy={}", server.profile()
                                                                                                                                  .id(), server.profile()
                                                                                                                                               .name(), server.profile()
                                                                                                                                                              .antiIdleSettings()
                                                                                                                                                              .enabled(), server.profile()
                                                                                                                                                                                .terminalPreferences()
                                                                                                                                                                                .pastePolicy());
            controller.saveSettings(frame);
        });
        model.registerRevertAction(tabId, () -> {
            SavedServerProfile currentProfile = server.profile();
            AntiIdleSettings currentAntiIdle = currentProfile.antiIdleSettings();
            pasteBox.setSelectedItem(currentProfile.terminalPreferences()
                                                   .pastePolicy());
            enabledBox.setSelected(currentAntiIdle.enabled());
            intervalSpinner.setValue(currentAntiIdle.intervalSeconds());
            sequenceField.setText(currentAntiIdle.sequence());
        });
        return panel;
    }

    private void registerServerTerminalVisual(SwitchingConfigurationTabModel model, String tabId, JFrame frame,
                                              ServerConfigurationModel server, MainWindowConfigurationController controller) {
        String owner = server.persisted() ? "Saved to this profile in Audatty."
                : "Saved to this profile’s Audatty overlay. OpenSSH fields are read-only.";
        registerTerminalVisual(model, tabId, controller.canEditTerminalVisual(server), owner,
                frame, () -> server.profile().terminalPreferences(), () -> controller.ancestorTerminalPreferences(server),
                visual -> controller.saveTerminalVisual(frame, server, visual));
    }

    private void registerTerminalVisual(SwitchingConfigurationTabModel model, String tabId, boolean editable, String owner,
                                        JFrame frame, Supplier<InheritableTerminalPreferences> current,
                                        Supplier<TerminalPreferences> ancestor, SaveTerminalVisual save) {
        if (!editable) {
            model.registerReadOnlyTab(tabId, ignored -> {
                JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
                panel.add(new JLabel("Visual settings are unavailable because this target cannot be uniquely addressed."), "span");
                return panel;
            });
            return;
        }
        model.registerTab(tabId, ignored -> terminalVisualPanel(frame, owner, current, ancestor.get(), save, model, tabId));
    }

    @FunctionalInterface
    private interface SaveTerminalVisual {
        void save(TerminalVisualPreferences visual) throws IOException;
    }

    private JPanel terminalVisualPanel(
            JFrame frame,
            String owner,
            Supplier<InheritableTerminalPreferences> current,
            TerminalPreferences ancestor,
            SaveTerminalVisual save,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        InheritableTerminalPreferences preferences = current.get();
        JTextField fontField = new JTextField(nullToEmpty(preferences.fontFamily()), 18);
        JTextField fontSizeField = new JTextField(preferences.fontSize() == null ? "" : preferences.fontSize()
                                                                                                   .toString(), 8);
        JComboBox<TerminalThemeName> themeBox = nullableCombo(TerminalThemeName.values(), preferences.theme());
        JComboBox<CursorStyle> cursorBox = nullableCombo(CursorStyle.values(), preferences.cursorStyle());
        JComboBox<FontRenderingMode> fontRenderingBox = nullableCombo(FontRenderingMode.values(), preferences.fontRenderingMode());
        JTextField scrollbackField = new JTextField(preferences.scrollbackSize() == null ? "" : preferences.scrollbackSize()
                                                                                                           .toString(), 8);
        JTextField borderColorField = new JTextField(nullToEmpty(preferences.borderColor()), 8);
        JTextField borderSizeField = new JTextField(preferences.borderSize() == null ? "" : preferences.borderSize()
                                                                                                       .toString(), 8);
        JTextField tintColorField = new JTextField(nullToEmpty(preferences.tintColor()), 8);
        JTextField tintStrengthField = new JTextField(preferences.tintStrength() == null ? "" : preferences.tintStrength()
                                                                                                           .toString(), 8);
        JSlider tintStrengthSlider = new JSlider(0, 100, preferences.tintStrength() == null ? 0 : preferences.tintStrength());
        tintStrengthSlider.setMajorTickSpacing(50);
        tintStrengthSlider.setPaintTicks(true);
        tintStrengthSlider.setPaintLabels(true);
        TerminalVisualPreview visualPreview = new TerminalVisualPreview(ancestor, fontField, fontSizeField, themeBox, fontRenderingBox, borderColorField, borderSizeField, tintColorField, tintStrengthField);
        tintStrengthSlider.addChangeListener(event -> {
            int value = tintStrengthSlider.getValue();
            if (!Integer.valueOf(value).equals(optionalIntegerOrNull(tintStrengthField.getText()))) {
                tintStrengthField.setText(Integer.toString(value));
            }
        });
        List<JTextField> previewFields = List.of(fontField, fontSizeField, borderColorField, borderSizeField, tintColorField, tintStrengthField);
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
        panel.add(new JLabel("Effective font"), "");
        panel.add(effectiveFont, "growx, wrap 2");
        addInheritedRow(panel, "Font family", fontField, "Ancestor value: " + ancestor.fontFamily(), () -> fontField.setText(""));
        addInheritedRow(panel, "Font size", fontSizeField, "Ancestor value: " + ancestor.fontSize(), () -> fontSizeField.setText(""));
        addInheritedRow(panel, "Theme", themeBox, "Ancestor value: " + ancestor.theme(), () -> themeBox.setSelectedItem(null));
        addInheritedRow(panel, "Cursor", cursorBox, "Ancestor value: " + ancestor.cursorStyle(), () -> cursorBox.setSelectedItem(null));
        addInheritedRow(panel, "Font rendering", fontRenderingBox, "Ancestor value: " + ancestor.fontRenderingMode(), () -> fontRenderingBox.setSelectedItem(null));
        addInheritedRow(panel, "Scrollback", scrollbackField, "Ancestor value: " + ancestor.scrollbackSize(), () -> scrollbackField.setText(""));
        addInheritedRow(panel, "Border color", colorFieldPanel(frame, borderColorField), "Ancestor value: " + colorLabel(ancestor.borderColor()), () -> borderColorField.setText(""));
        addInheritedRow(panel, "Border size", borderSizeField, "Ancestor value: " + valueLabel(ancestor.borderSize()), () -> borderSizeField.setText(""));
        addInheritedRow(panel, "Tint color", colorFieldPanel(frame, tintColorField), "Ancestor value: " + colorLabel(ancestor.tintColor()), () -> tintColorField.setText(""));
        addInheritedRow(panel, "Tint strength", tintStrengthPanel(tintStrengthField, tintStrengthSlider), "Ancestor value: " + valueLabel(ancestor.tintStrength()), () -> {
            tintStrengthSlider.setValue(0);
            tintStrengthField.setText("");
        });
        panel.add(new JLabel("Preview"), "");
        panel.add(visualPreview, "growx, h 96!, wrap 2");
        Runnable reload = () -> {
            InheritableTerminalPreferences saved = current.get();
            fontField.setText(nullToEmpty(saved.fontFamily()));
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
            var effective = saved.applyTo(ancestor);
            effectiveFont.setText(effective.fontFamily() + " " + effective.fontSize());
            status.setText(owner);
            visualPreview.repaint();
        };
        reload.run();
        model.registerSaveAction(tabId, () -> {
            try {
                final String fontFamily = blankToNull(fontField.getText());
                final Integer fontSize = optionalInteger(fontSizeField.getText());
                final TerminalThemeName theme = selectedNullable(themeBox);
                final CursorStyle cursorStyle = selectedNullable(cursorBox);
                final FontRenderingMode fontRenderingMode = selectedNullable(fontRenderingBox);
                final Integer scrollbackSize = optionalInteger(scrollbackField.getText());
                final String borderColor = blankToNull(borderColorField.getText());
                final Integer borderSize = optionalInteger(borderSizeField.getText());
                final String tintColor = blankToNull(tintColorField.getText());
                final Integer tintStrength = optionalInteger(tintStrengthField.getText());
                save.save(new TerminalVisualPreferences(fontFamily, fontSize, theme, cursorStyle, fontRenderingMode,
                        scrollbackSize, borderColor, borderSize, tintColor, tintStrength));
                reload.run();
            } catch (NumberFormatException exception) {
                status.setText("Font size, scrollback, border size, and tint strength require whole numbers.");
            } catch (IllegalArgumentException | IOException exception) {
                status.setText(exception.getMessage());
            }
        });
        model.registerRevertAction(tabId, reload);
        return panel;
    }

    private JPanel terminalShellIntegrationPanel(
            JFrame frame,
            Supplier<InheritableTerminalPreferences> current,
            TerminalPreferences ancestor,
            Consumer<InheritableTerminalPreferences> saveConsumer,
            MainWindowConfigurationController controller,
            SwitchingConfigurationTabModel model,
            String tabId
    ) {
        JComboBox<PastePolicy> pasteBox = nullableCombo(PastePolicy.values(), current.get().pastePolicy());
        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        addInheritedRow(panel, "Paste policy", pasteBox, "Ancestor value: " + ancestor.pastePolicy(), () -> pasteBox.setSelectedItem(null));
        model.registerSaveAction(tabId, () -> {
            final PastePolicy pastePolicy = selectedNullable(pasteBox);
            var preferences = current.get();
            InheritableTerminalPreferences updated = new InheritableTerminalPreferences(preferences.fontFamily(), preferences.fontSize(), preferences.theme(), preferences.cursorStyle(), preferences.fontRenderingMode(), preferences.scrollbackSize(), pastePolicy, preferences.borderColor(), preferences.borderSize(), preferences.tintColor(), preferences.tintStrength(), preferences.parserPluginId());
            saveConsumer.accept(updated);
            log.info("Terminal shell integration settings saved pastePolicy={}", updated.pastePolicy());
            controller.saveSettings(frame);
            controller.refreshCurrentWorkspace(frame);
        });
        model.registerRevertAction(tabId, () -> pasteBox.setSelectedItem(current.get().pastePolicy()));
        return panel;
    }

    private JPanel editorPanel(String columns) {
        return new JPanel(GuiLayouts.settingsForm(columns));
    }

    private <T> JComboBox<T> nullableCombo(T[] values, T selected) {
        JComboBox<T> comboBox = new JComboBox<>();
        comboBox.addItem(null);
        for (T value : values) {
            comboBox.addItem(value);
        }
        comboBox.setSelectedItem(selected);
        return comboBox;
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
        JButton inheritButton = new JButton(new InheritIcon());
        inheritButton.setToolTipText(tooltip);
        inheritButton.setPreferredSize(new Dimension(24, 24));
        inheritButton.addActionListener(event -> clearAction.run());
        panel.add(new JLabel(label), "");
        panel.add(component, "growx");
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

    private Integer optionalIntegerOrNull(String text) {
        try {
            return optionalInteger(text);
        } catch (NumberFormatException exception) {
            log.trace("Ignoring non-numeric optional integer while updating live preview value={}", text, exception);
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
    private interface SimpleDocumentListener extends DocumentListener {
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

    private static final class InheritIcon implements Icon {

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            graphics.setColor(new Color(75, 85, 99));
            graphics.drawArc(x + 3, y + 3, 10, 10, 45, 270);
            graphics.drawLine(x + 4, y + 8, x + 2, y + 12);
            graphics.drawLine(x + 4, y + 8, x + 8, y + 10);
        }

        @Override
        public int getIconWidth() {
            return 16;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    private final class TerminalVisualPreview extends JComponent {
        private static final long serialVersionUID = 1L;
        private final transient TerminalPreferences ancestor;
        private final transient JTextField fontField;
        private final transient JTextField fontSizeField;
        private final transient JComboBox<TerminalThemeName> themeBox;
        private final transient JComboBox<FontRenderingMode> fontRenderingBox;
        private final transient JTextField borderColorField;
        private final transient JTextField borderSizeField;
        private final transient JTextField tintColorField;
        private final transient JTextField tintStrengthField;
        private final Color[] sampleColors = { Color.WHITE, Color.BLACK, new Color(25, 80, 180), new Color(180, 40, 40), new Color(40, 140, 80), new Color(230, 190, 50), new Color(130, 80, 170), new Color(50, 160, 170), new Color(130, 130, 130) };

        private TerminalVisualPreview(
                TerminalPreferences ancestor,
                JTextField fontField,
                JTextField fontSizeField,
                JComboBox<TerminalThemeName> themeBox,
                JComboBox<FontRenderingMode> fontRenderingBox,
                JTextField borderColorField,
                JTextField borderSizeField,
                JTextField tintColorField,
                JTextField tintStrengthField
        ) {
            this.ancestor = ancestor;
            this.fontField = fontField;
            this.fontSizeField = fontSizeField;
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
                String fontFamily = blankToNull(fontField.getText());
                if (fontFamily == null) {
                    fontFamily = ancestor.fontFamily();
                }
                FontRenderingMode fontRenderingMode = selectedNullable(fontRenderingBox);
                if (fontRenderingMode == null) {
                    fontRenderingMode = ancestor.fontRenderingMode();
                }
                int fontSize = Optional.ofNullable(optionalIntegerOrNull(fontSizeField.getText()))
                                       .orElse(ancestor.fontSize());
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
                final int previewFontSize = Math.clamp(fontSize, 9, 22);
                graphics2d.setFont(new Font(fontFamily, Font.PLAIN, previewFontSize));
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
