package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.settings.*;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.Scope;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Rectangle;
import java.awt.Window;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledOnOs(OS.WINDOWS)
class DisplayAppearanceDialogAcceptanceTest {
    enum Target { APPLICATION, GROUP, CONNECTION, IMPORTED }
    private static final DisplayId DISPLAY = new DisplayId("monitor");
    @TempDir Path home;

    @ParameterizedTest
    @EnumSource(Target.class)
    void stagesTheScopeProfileAndCommitsThroughTheParent(Target target) throws Exception {
        var store = writeSettings();
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("Appearance editing must not open a connection.");
        }, () -> DisplaySetup.current().orElse(null), () -> List.of(currentDisplay()))) {
            Component parent = selectEditor(app, target);
            edt(() -> fontSizeField(parent).setText("18"));
            var dialog = openDisplayEditor(parent);
            assertThat(edt(() -> children(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                    .map(JLabel::getText).filter(java.util.Objects::nonNull).anyMatch(text -> text.contains("Example display")))).isTrue();
            edt(() -> buttons(dialog).filter(button -> "Save current".equals(button.getText())).findFirst().orElseThrow().doClick(0));
            var scope = switch (target) {
                case APPLICATION -> Scope.application();
                case GROUP -> Scope.group(new GroupIdentity("internal", "team"));
                case CONNECTION -> Scope.connection(new EffectiveConnectionExplanation.ProfileIdentity("internal", "gateway"));
                case IMPORTED -> Scope.imported("ssh-config", "imported");
            };
            assertThat(store.load().configurationTree().displayAppearanceProfiles(scope)).isEmpty();
            edt(() -> {
                var table = children(dialog).filter(JTable.class::isInstance).map(JTable.class::cast).findFirst().orElseThrow();
                assertThat(table.getRowCount()).isEqualTo(1);
                assertThat(table.getValueAt(0, 0)).isEqualTo("Current display");
                assertThat(table.getValueAt(0, 3)).isEqualTo(18);
                var renderer = table.getCellRenderer(0, 0);
                var marker = (JLabel) table.prepareRenderer(renderer, 0, 0);
                assertThat(marker.getIcon()).isNotNull();
                assertThat(marker.getAccessibleContext().getAccessibleName()).isEqualTo("Current display");
                assertThat(marker.getAccessibleContext().getAccessibleDescription()).isEqualTo("Current display");
                var normal = (JLabel) renderer.getTableCellRendererComponent(table, "", false, false, 0, 0);
                assertThat(normal.getAccessibleContext().getAccessibleDescription()).isNull();
                buttons(dialog).filter(button -> "Close".equals(button.getText())).findFirst().orElseThrow().doClick(0);
            });
            edt(() -> buttons(parent).filter(button -> (target == Target.APPLICATION ? "Save" : "Save All").equals(button.getText()))
                    .findFirst().orElseThrow().doClick(0));
            await(() -> hasPersistedRow(store, scope));
            assertThat(store.load().configurationTree().displayAppearanceProfiles(scope)).singleElement().satisfies(profile -> {
                assertThat(profile.display()).isEqualTo(DISPLAY);
                assertThat(profile.appearance().visual().fontSize()).isEqualTo(18);
            });
        }
    }

    private static JTextField fontSizeField(Component editor) {
        return (JTextField) children(editor).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .filter(label -> label.isShowing() && "Font size".equals(label.getText())).findFirst().orElseThrow().getLabelFor();
    }

    @Test
    void stagesRememberPositionWithoutTakingAnAppearanceSnapshot() throws Exception {
        var store = writeSettings();
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("Appearance editing must not open a connection.");
        }, () -> DisplaySetup.current().orElse(null), () -> List.of(currentDisplay()))) {
            var parent = selectEditor(app, Target.APPLICATION);
            var dialog = openDisplayEditor(parent);
            edt(() -> buttons(dialog).filter(button -> "Remember position".equals(button.getText()))
                    .findFirst().orElseThrow().doClick(0));
            assertThat(store.load().configurationTree().displayPositionPreferences()).isEmpty();
            edt(() -> buttons(dialog).filter(button -> "Close".equals(button.getText())).findFirst().orElseThrow().doClick(0));
            edt(() -> buttons(parent).filter(button -> "Save".equals(button.getText())).findFirst().orElseThrow().doClick(0));
            await(() -> {
                try {
                    return !store.load().configurationTree().displayPositionPreferences().isEmpty();
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            });
            var tree = store.load().configurationTree();
            assertThat(tree.displayPositionPreferences()).containsExactly(new DisplayPositionPreference(DISPLAY, "Example display"));
            assertThat(tree.displayAppearanceProfiles(Scope.application())).isEmpty();
        }
    }

    @Test
    void keepsADirtyCandidateOnItsDisplayAndRevertsOfflineRemoval() throws Exception {
        var store = writeSettings();
        var scope = Scope.group(new GroupIdentity("internal", "team"));
        var offline = new DisplayAppearanceProfile(new DisplayId("offline"), "Offline screen",
                DisplayAppearanceSnapshot.capture(TerminalPreferences.defaults(), false));
        var baseline = store.load();
        store.save(baseline.withConfigurationTree(baseline.configurationTree().withDisplayAppearanceProfiles(scope, List.of(offline))));
        var observation = new AtomicReference<>(currentDisplay());
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("Appearance editing must not open a connection.");
        }, () -> DisplaySetup.current().orElse(null), () -> List.of(observation.get()))) {
            var parent = selectEditor(app, Target.GROUP);
            var dialog = openDisplayEditor(parent);
            edt(() -> {
                var table = children(dialog).filter(JTable.class::isInstance).map(JTable.class::cast).findFirst().orElseThrow();
                assertThat(table.getValueAt(0, 0)).isEqualTo("");
                table.setRowSelectionInterval(0, 0);
                buttons(dialog).filter(button -> "Remove".equals(button.getText())).findFirst().orElseThrow().doClick(0);
                assertThat(table.getRowCount()).isZero();
                var sizeLabel = children(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                        .filter(label -> "Font size".equals(label.getText())).findFirst().orElseThrow();
                ((JTextField) sizeLabel.getLabelFor()).setText("23");
            });
            var original = observation.get();
            observation.set(new DisplayObservation("changed", original.logicalBounds(), "Second display", 2560, 1440,
                    1, 1, Optional.empty(), Optional.of(new DisplayId("second"))));
            await(() -> buttons(dialog).anyMatch(button -> "Save current".equals(button.getText()) && !button.isEnabled()));
            edt(() -> buttons(dialog).filter(button -> "Close".equals(button.getText())).findFirst().orElseThrow().doClick(0));
            edt(() -> buttons(parent).filter(button -> "Revert All".equals(button.getText())).findFirst().orElseThrow().doClick(0));
            assertThat(store.load().configurationTree().displayAppearanceProfiles(scope)).containsExactly(offline);
        }
    }

    private static JDialog openDisplayEditor(Component parent) throws InterruptedException {
        SwingUtilities.invokeLater(() -> buttons(parent).filter(button -> "Display Appearance…".equals(button.getText()))
                .findFirst().orElseThrow().doClick(0));
        await(() -> displayDialog().isPresent());
        var dialog = edt(() -> displayDialog().orElseThrow());
        await(() -> buttons(dialog).anyMatch(button -> "Save current".equals(button.getText()) && button.isEnabled()));
        return dialog;
    }

    private static boolean hasPersistedRow(ApplicationSettingsStore store, Scope scope) {
        try {
            return !store.load().configurationTree().displayAppearanceProfiles(scope).isEmpty();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private Component selectEditor(GuiWorkspaceFixture app, Target target) throws Exception {
        if (target == Target.APPLICATION) {
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Settings…").doClick(0));
            return app.dialog("Settings");
        }
        edt(() -> {
            var tree = app.factory.connectionTree;
            var root = (DefaultMutableTreeNode) tree.getModel().getRoot();
            var rows = root.preorderEnumeration().asIterator();
            while (rows.hasNext()) {
                var row = (DefaultMutableTreeNode) rows.next();
                var owner = row.getUserObject();
                boolean match = switch (target) {
                    case GROUP -> owner instanceof GroupNode group && group.id().equals("team");
                    case CONNECTION -> owner instanceof ServerNode server && server.profile().id().equals("gateway");
                    case IMPORTED -> owner instanceof ServerNode server && server.sourceId().equals("ssh-config");
                    default -> false;
                };
                if (match) {
                    tree.setSelectionPath(new TreePath(row.getPath()));
                    break;
                }
            }
            var tabs = children(app.frame).filter(JTabbedPane.class::isInstance).map(JTabbedPane.class::cast)
                    .filter(pane -> pane.indexOfTab("Appearance") >= 0).findFirst().orElseThrow();
            tabs.setSelectedIndex(tabs.indexOfTab("Appearance"));
        });
        return app.frame;
    }

    private static Optional<JDialog> displayDialog() {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && dialog.getTitle().equals("Display Appearance")).findFirst();
    }

    private ApplicationSettingsStore writeSettings() throws Exception {
        Files.writeString(Files.createDirectories(home.resolve(".ssh")).resolve("config"),
                "Host imported\n  HostName example.test\n  User operator\n");
        var store = new ApplicationSettingsStore(Files.createDirectories(home.resolve(".audatty")).resolve("settings.json"),
                new SettingsJsonMapper());
        var profile = new SavedServerProfile("gateway", "Gateway", "example.test", 22, "operator",
                SavedServerAuthentication.KEYBOARD_INTERACTIVE, "", "", InheritableTerminalPreferences.empty());
        var settings = ApplicationSettings.defaults();
        var tree = GroupEdits.create(settings.configurationTree(), new GroupIdentity("internal", "root"), "team", "Team");
        store.save(settings.withConfigurationTree(GroupEdits.addProfile(tree, new GroupIdentity("internal", "team"), profile)));
        return store;
    }

    private static DisplayObservation currentDisplay() {
        return new DisplayObservation("temporary", new Rectangle(-5000, -5000, 10000, 10000), "Example display",
                3840, 2160, 1.25, 1.25, Optional.empty(), Optional.of(DISPLAY));
    }
}
