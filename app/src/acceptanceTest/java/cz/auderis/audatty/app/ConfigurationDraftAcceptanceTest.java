package cz.auderis.audatty.app;

import com.sun.jna.Platform;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.FontRenderingMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Rectangle;
import java.awt.Component;
import java.awt.Font;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class ConfigurationDraftAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(strings = {"Connection", "Authentication", "Effective settings"})
    void shouldCommitAndRevertAllEditableTabs(String saveFrom) throws Exception {
        try (var app = fixture()) {
            app.select(edt(() -> app.profile("gateway")));
            var tabs = edt(() -> tabs(app));
            int saveTab = edt(() -> tabs.indexOfTab(saveFrom));
            SwingUtilities.invokeLater(() -> {
                tabs.setSelectedIndex(tabs.indexOfTab("Connection"));
                textField(tabs, "gateway.example.test").setText("new.example.test");
                tabs.setSelectedIndex(tabs.indexOfTab("Authentication"));
                authenticationField(tabs).setSelectedItem(cz.auderis.audatty.settings.SavedServerAuthentication.PASSWORD);
                tabs.setSelectedIndex(saveTab);
                saveButton(app).doClick(0);
            });
            await(() -> "new.example.test".equals(app.profile("gateway").profile().host()));
            assertThat(edt(() -> app.profile("gateway").profile().authentication()))
                    .isEqualTo(cz.auderis.audatty.settings.SavedServerAuthentication.PASSWORD);
            byte[] saved = Files.readAllBytes(app.settingsFile);
            edt(() -> {
                tabs.setSelectedIndex(tabs.indexOfTab("Connection"));
                var host = textField(tabs, "new.example.test");
                host.setText("draft.example.test");
                tabs.setSelectedIndex(tabs.indexOfTab("Authentication"));
                var auth = authenticationField(tabs);
                auth.setSelectedItem(cz.auderis.audatty.settings.SavedServerAuthentication.KEYBOARD_INTERACTIVE);
                buttons(app.frame).filter(button -> "Revert All".equals(button.getText())).findFirst().orElseThrow().doClick(0);
                assertThat(host.getText()).isEqualTo("new.example.test");
                assertThat(auth.getSelectedItem()).isEqualTo(cz.auderis.audatty.settings.SavedServerAuthentication.PASSWORD);
            });
            assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(saved);
        }
    }

    @Test
    void shouldProtectDirtyEditorOnNavigation() throws Exception {
        try (var app = fixture()) {
            app.select(edt(() -> app.profile("gateway")));
            byte[] baseline = Files.readAllBytes(app.settingsFile);
            edt(() -> {
                var tabs = tabs(app);
                tabs.setSelectedIndex(tabs.indexOfTab("Connection"));
                textField(tabs, "gateway.example.test").setText("draft.example.test");
            });
            SwingUtilities.invokeLater(() -> app.select(app.profile("staging")));
            app.answer(app.dialog("Unsaved Changes"), "Stay");
            await(() -> ((javax.swing.tree.DefaultMutableTreeNode) app.factory.connectionTree.getLastSelectedPathComponent())
                    .getUserObject() == app.profile("gateway"));
            assertThat(edt(() -> textField(tabs(app), "draft.example.test").getText())).isEqualTo("draft.example.test");
            SwingUtilities.invokeLater(() -> app.select(app.profile("staging")));
            app.answer(app.dialog("Unsaved Changes"), "Discard");
            await(() -> children(app.frame).filter(javax.swing.JLabel.class::isInstance)
                    .map(javax.swing.JLabel.class::cast).anyMatch(label -> "operator@staging.example.test:22".equals(label.getText())));
            assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(baseline);
        }
    }

    private enum Rejection { INVALID_PORT, WRITE_FAILURE, REPLACED_PROFILE }

    @ParameterizedTest
    @EnumSource(Rejection.class)
    void shouldKeepAllTabsDirtyAfterRejectedSave(Rejection rejection) throws Exception {
        try (var app = fixture()) {
            app.select(edt(() -> app.profile("gateway")));
            var originalProfile = edt(() -> app.profile("gateway").profile());
            if (rejection == Rejection.WRITE_FAILURE) Files.writeString(app.settingsFile, "{");
            byte[] previousSettings = Files.readAllBytes(app.settingsFile);
            var tabs = edt(() -> tabs(app));
            int connectionTab = edt(() -> tabs.indexOfTab("Connection"));
            int authTab = edt(() -> tabs.indexOfTab("Authentication"));
            edt(() -> {
                tabs.setSelectedIndex(connectionTab);
                textField(tabs, originalProfile.host()).setText("draft.example.test");
                if (rejection == Rejection.INVALID_PORT) {
                    textField(tabs, Integer.toString(originalProfile.port())).setText("65536");
                }
                tabs.setSelectedIndex(authTab);
                authenticationField(tabs).setSelectedItem(SavedServerAuthentication.PASSWORD);
            });
            if (rejection == Rejection.REPLACED_PROFILE) app.replaceFixtureHost("gateway");
            var publishedProfile = edt(() -> app.profile("gateway").profile());
            SwingUtilities.invokeLater(() -> saveButton(app).doClick(0));
            var feedback = app.dialog(rejection == Rejection.INVALID_PORT ? "Check Configuration" : "Save configuration");
            app.answer(feedback, "OK");
            await(() -> !feedback.isShowing());
            edt(() -> {
                assertThat(app.profile("gateway").profile()).isEqualTo(publishedProfile);
                if (rejection == Rejection.INVALID_PORT) assertThat(tabs.getSelectedIndex()).isEqualTo(connectionTab);
                assertThat(tabs.getTitleAt(connectionTab)).isEqualTo("Connection *");
                assertThat(tabs.getTitleAt(authTab)).isEqualTo("Authentication *");
                tabs.setSelectedIndex(authTab);
                assertThat(authenticationField(tabs).getSelectedItem()).isEqualTo(SavedServerAuthentication.PASSWORD);
                tabs.setSelectedIndex(connectionTab);
                assertThat(textField(tabs, "draft.example.test").getText()).isEqualTo("draft.example.test");
            });
            assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(previousSettings);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {920, 1100})
    void shouldKeepCommitActionsInsideTheProfileEditor(int width) throws Exception {
        try (var app = fixture()) {
            edt(() -> app.frame.setSize(width, width == 920 ? 560 : 720));
            app.select(edt(() -> app.profile("gateway")));
            Rectangle action = edt(() -> {
                var save = saveButton(app);
                return SwingUtilities.convertRectangle(save.getParent(), save.getBounds(), app.frame.getRootPane());
            });
            assertThat(edt(() -> app.frame.getRootPane().getVisibleRect().contains(action))).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldChooseAndInheritFontsInAppearance(boolean group) throws Exception {
        try (var app = fixture()) {
            app.select(edt(() -> app.profile("gateway")));
            String family = Platform.isWindows() ? "Courier New" : Font.DIALOG_INPUT;
            String face = new Font(family, Font.BOLD | Font.ITALIC, 19).getFontName(Locale.ROOT);
            edt(() -> {
                if (group) app.factory.connectionTree.setSelectionPath(app.factory.connectionTree.getSelectionPath().getParentPath());
                var tabs = tabs(app);
                tabs.setSelectedIndex(tabs.indexOfTab("Appearance"));
                var appearance = tabs.getSelectedComponent();
                var combos = children(appearance).filter(JComboBox.class::isInstance).map(JComboBox.class::cast).toList();
                assertThat(combos).hasSize(3);
                assertThat(appearanceField(appearance, "Font family").isEditable()).isFalse();
                @SuppressWarnings("unchecked")
                var rendering = (JComboBox<FontRenderingMode>) combos.get(2);
                var rendered = rendering.getRenderer().getListCellRendererComponent(new JList<>(),
                        FontRenderingMode.CLEAR_TYPE, 0, false, false);
                assertThat(((JLabel) rendered).getText()).isEqualTo("ClearType");
            });
            chooseFont(app, family, face, false);
            assertThat(edt(() -> appearanceField(tabs(app).getSelectedComponent(), "Font family").getText())).isEmpty();
            assertThat(edt(() -> appearanceField(tabs(app).getSelectedComponent(), "Font size").getText())).isEmpty();
            chooseFont(app, family, face, true);
            await(() -> family.equals(appearanceField(tabs(app).getSelectedComponent(), "Font family").getText()));
            assertThat(edt(() -> appearanceField(tabs(app).getSelectedComponent(), "Font size").getText())).isEqualTo("19");
            edt(() -> saveButton(app).doClick(0));
            assertThat(Files.readString(app.settingsFile)).contains(family, face);
            edt(() -> {
                var appearance = tabs(app).getSelectedComponent();
                buttons(appearance).filter(button -> "Use inherited".equals(button.getText())
                        && "Use inherited Font family".equals(button.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow().doClick(0);
                assertThat(appearanceField(appearance, "Font family").getText()).isEmpty();
                saveButton(app).doClick(0);
            });
            assertThat(Files.readString(app.settingsFile)).doesNotContain(family, face);
        }
    }

    @ParameterizedTest
    @CsvSource({"Appearance,Font size,0,14", "Terminal,Scrollback lines,999,1000", "Appearance,Border size,-5,2", "Appearance,Tint strength,101,25"})
    void shouldMarkInvalidConfigurationNumbersBeforeSaving(String page, String label, String invalid, String valid) throws Exception {
        try (var app = fixture()) {
            app.select(edt(() -> app.profile("gateway")));
            edt(() -> {
                var tabs = tabs(app);
                tabs.setSelectedIndex(tabs.indexOfTab(page));
                var field = appearanceField(tabs.getSelectedComponent(), label);
                assertThat(field.getClientProperty("JComponent.outline")).isNull();
                for (String input : new String[]{"not a number", "2147483648", invalid}) {
                    field.setText(input);
                    assertThat(field.getClientProperty("JComponent.outline")).isEqualTo("error");
                    assertThat(field.getToolTipText()).startsWith(label);
                }
                field.setText(valid);
                assertThat(field.getClientProperty("JComponent.outline")).isNull();
                field.setText("");
                assertThat(field.getClientProperty("JComponent.outline")).isNull();
            });
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1280, 3840})
    void keepsScopedSettingsReadableAtDesktopWidths(int width) throws Exception {
        try (var app = fixture()) {
            app.select(edt(() -> app.profile("gateway")));
            edt(() -> {
                app.frame.setBounds(0, 0, width - 24, 680);
                var tabs = tabs(app);
                assertThat(tabs.indexOfTab("Presentation")).isNegative();
                tabs.setSelectedIndex(tabs.indexOfTab("Connection"));
                assertThat(appearanceField(tabs.getSelectedComponent(), "Presentation title")).isNotNull();
                tabs.setSelectedIndex(tabs.indexOfTab("Appearance"));
                app.frame.validate();
                var page = tabs.getSelectedComponent();
                var size = appearanceField(page, "Font size");
                var position = SwingUtilities.convertPoint(size, 0, 0, page);
                assertThat(position.x).isBetween(1, 280);
                assertThat(size.getWidth()).isBetween(30, 112);
                assertThat(children(page).filter(JLabel.class::isInstance).map(JLabel.class::cast))
                        .noneMatch(label -> label.getText().startsWith("Scrollback"));
                tabs.setSelectedIndex(tabs.indexOfTab("Terminal"));
                assertThat(appearanceField(tabs.getSelectedComponent(), "Scrollback lines")).isNotNull();
                assertThat(children(tabs.getSelectedComponent()).filter(JLabel.class::isInstance).map(JLabel.class::cast))
                        .noneMatch(label -> label.getText().contains("anti-idle"));
                assertThat(tabs.indexOfTab("Notifications")).isNotNegative();
            });
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void savesNotificationOverridesThroughTheScopedDraft(boolean group) throws Exception {
        try (var app = fixture()) {
            app.select(edt(() -> app.profile("gateway")));
            edt(() -> {
                if (group) app.factory.connectionTree.setSelectionPath(app.factory.connectionTree.getSelectionPath().getParentPath());
                var tabs = tabs(app);
                tabs.setSelectedIndex(tabs.indexOfTab("Notifications"));
            });
            app.clickLater("Edit Policy…");
            var policy = app.dialog("Notification Policy");
            app.answer(policy, "Choose Sound…");
            var sound = childDialog(policy, "Notification Sound");
            edt(() -> {
                var preview = buttons(sound).filter(b -> "Play sound preview".equals(b.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                var browse = buttons(sound).filter(b -> "Browse…".equals(b.getText())).findFirst().orElseThrow();
                assertThat(preview.isEnabled()).isFalse();
                buttons(sound).filter(b -> "Custom".equals(b.getText())).findFirst().orElseThrow().doClick();
                assertThat(browse.isEnabled()).isTrue();
                assertThat(preview.isEnabled()).isTrue();
                buttons(sound).filter(b -> "Default".equals(b.getText())).findFirst().orElseThrow().doClick();
                assertThat(browse.isEnabled()).isFalse();
                assertThat(preview.isEnabled()).isTrue();
            });
            app.answer(sound, "OK");
            await(() -> !sound.isShowing());
            app.answer(policy, "Apply");
            await(() -> !policy.isShowing());
            assertThat(Files.readString(app.settingsFile)).doesNotContain("soundCue");
            app.clickLater("Save All");
            var mapper = new cz.auderis.audatty.settings.SettingsJsonMapper().objectMapper();
            await(() -> {
                try {
                    var saved = mapper.readValue(app.settingsFile.toFile(), cz.auderis.audatty.settings.ApplicationSettings.class);
                    var terminal = group ? saved.rootGroup().terminalPreferences()
                            : saved.rootGroup().servers().stream().filter(server -> server.id().equals("gateway"))
                            .findFirst().orElseThrow().terminalPreferences();
                    return terminal.notifications() != null && terminal.notifications().soundCue().mode()
                            == cz.auderis.audatty.settings.SessionAttentionSettings.SoundMode.DEFAULT;
                } catch (java.io.IOException pendingWrite) {
                    return false;
                }
            });
        }
    }

    @Test
    void editsAndClearsATagNotificationPolicyInTheTagManager() throws Exception {
        try (var app = fixture()) {
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Manage Connection Tags…").doClick(0));
            var manager = app.dialog("Manage Connection Tags");
            app.answer(manager, "New Tag…");
            var create = childDialog(manager, "New Tag");
            edt(() -> children(create).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .findFirst().orElseThrow().setText("Production"));
            app.answer(create, "OK");
            await(() -> !create.isShowing() && children(manager).filter(JTabbedPane.class::isInstance)
                    .map(JTabbedPane.class::cast).anyMatch(pane -> pane.indexOfTab("Notifications") >= 0
                            && pane.isEnabledAt(pane.indexOfTab("Notifications"))));
            edt(() -> {
                var tabs = children(manager).filter(JTabbedPane.class::isInstance).map(JTabbedPane.class::cast).findFirst().orElseThrow();
                tabs.setSelectedIndex(tabs.indexOfTab("Notifications"));
            });
            app.answer(manager, "Edit Policy…");
            var policy = childDialog(manager, "Notification Policy");
            app.answer(policy, "Apply");
            await(() -> !policy.isShowing() && buttons(manager)
                    .anyMatch(button -> "Use Inherited Policy".equals(button.getText()) && button.isEnabled()));
            assertThat(Files.readString(app.settingsFile)).contains("\"notifications\"");
            app.answer(manager, "Use Inherited Policy");
            await(() -> buttons(manager).anyMatch(button -> "Use Inherited Policy".equals(button.getText()) && !button.isEnabled()));
            app.answer(manager, "Close");
            await(() -> !manager.isShowing());
        }
    }

    private static javax.swing.JDialog childDialog(java.awt.Window owner, String title) throws InterruptedException {
        java.util.function.Supplier<java.util.Optional<javax.swing.JDialog>> match = () ->
                java.util.Arrays.stream(owner.getOwnedWindows()).filter(javax.swing.JDialog.class::isInstance)
                        .map(javax.swing.JDialog.class::cast).filter(dialog -> dialog.isShowing() && title.equals(dialog.getTitle()))
                        .findFirst();
        await(() -> match.get().isPresent());
        return edt(() -> match.get().orElseThrow());
    }

    private static void chooseFont(GuiWorkspaceFixture app, String family, String face, boolean accept) throws InterruptedException {
        if (Platform.isWindows()) {
            WindowsFontChooserFixture.choose(app, family, 19, accept);
            return;
        }
        app.clickLater("Choose Font…");
        var dialog = app.dialog("Choose Font");
        edt(() -> {
            var options = children(dialog).filter(JComboBox.class::isInstance).map(JComboBox.class::cast).toList();
            options.get(0).setSelectedItem(family);
            options.get(1).setSelectedItem(face);
            assertThat(options.get(1).getSelectedItem()).isEqualTo(face);
            children(dialog).filter(JSpinner.class::isInstance).map(JSpinner.class::cast)
                    .findFirst().orElseThrow().setValue(19);
        });
        app.answer(dialog, accept ? "Choose Font" : "Cancel");
        await(() -> !dialog.isShowing());
    }

    private static JTextField appearanceField(Component appearance, String label) {
        return children(appearance).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .filter(caption -> label.equals(caption.getText())).map(JLabel::getLabelFor)
                .filter(JTextField.class::isInstance).map(JTextField.class::cast).findFirst().orElseThrow();
    }

    private GuiWorkspaceFixture fixture() throws java.io.IOException {
        return new GuiWorkspaceFixture(home, (p, size, listener) -> { throw new AssertionError("Unexpected connection"); });
    }

    private static JTextField textField(JTabbedPane tabs, String value) {
        return children(tabs.getSelectedComponent()).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                .filter(field -> value.equals(field.getText())).findFirst().orElseThrow();
    }

    private static JTabbedPane tabs(GuiWorkspaceFixture app) {
        return children(app.frame).filter(JTabbedPane.class::isInstance).map(JTabbedPane.class::cast).findFirst().orElseThrow();
    }

    private static JComboBox<?> authenticationField(JTabbedPane tabs) {
        return children(tabs.getSelectedComponent()).filter(JComboBox.class::isInstance)
                .map(JComboBox.class::cast).findFirst().orElseThrow();
    }

    private static javax.swing.AbstractButton saveButton(GuiWorkspaceFixture app) {
        return buttons(app.frame).filter(button -> button.isShowing() && "Save All".equals(button.getText()))
                .findFirst().orElseThrow();
    }
}
