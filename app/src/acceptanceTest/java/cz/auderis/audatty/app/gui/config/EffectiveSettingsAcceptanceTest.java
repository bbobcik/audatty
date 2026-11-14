package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.LookAndFeelInstaller;
import cz.auderis.audatty.app.config.AppConfigurationTabModule;
import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.EffectiveConnectionExplainer;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SshConfigVirtualSource;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalVisualPreferences;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.provider.CsvSource;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Component;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the actual saved-server configuration panels using only synthetic configuration. */
class EffectiveSettingsAcceptanceTest {

    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource({"true, 760", "true, 440", "false, 760", "false, 440"})
    void rendersReadOnlySettingsAndSource(boolean imported, int width) throws Exception {
        Path config = Files.writeString(directory.resolve("config"), """
                Host fixture
                  HostName fixture.example.test
                  User fixture-user
                  ProxyJump ignored.example.test
                Host *
                  Port 2244
                """);
        var fixture = onEdt(() -> create(imported, width, config));
        try {
            onEdt(() -> {
                var component = fixture.getContentPane();
                var tabs = first(component, JTabbedPane.class);
                int index = tabs.indexOfTab("Effective settings");
                assertThat(index).isPositive();
                tabs.setSelectedIndex(index);
                return null;
            });
            onEdt(() -> {
                var component = fixture.getContentPane();
                var tabs = first(component, JTabbedPane.class);
                var table = first(tabs.getSelectedComponent(), JTable.class);
                var buttons = descendants(component).filter(JButton.class::isInstance).map(JButton.class::cast)
                        .filter(button -> List.of("Save", "Revert").contains(button.getText())).toList();
                assertThat(buttons).hasSize(2).allMatch(button -> !button.isEnabled());
                assertThat(table.getRowCount()).isGreaterThan(20);
                assertThat(table.getValueAt(0, 1)).isEqualTo("fixture.example.test");
                assertThat(table.getValueAt(0, 2)).isEqualTo(imported ? "OpenSSH config (read-only)" : "Saved profile");
                assertThat(table.isCellEditable(0, 1)).isFalse();
                if (imported) {
                    int row = java.util.stream.IntStream.range(0, table.getRowCount())
                            .filter(i -> table.getValueAt(i, 0).equals("OpenSSH review · Port")).findFirst().orElseThrow();
                    assertThat(table.getValueAt(row, 1)).isEqualTo("Differs: 2244");
                    assertThat(table.getValueAt(row, 2)).isEqualTo("OpenSSH config line 6 (read-only)");
                    table.scrollRectToVisible(table.getCellRect(row, 0, true));
                }
                saveEvidence(component, (imported ? "imported-" : "local-") + width);
                return null;
            });
        } finally {
            onEdt(() -> {
                fixture.dispose();
                return null;
            });
        }
    }

    private static JFrame create(boolean imported, int width, Path config) throws Exception {
        var previousLookAndFeel = UIManager.getLookAndFeel();
        new LookAndFeelInstaller().install();
        var host = new SshConfigVirtualSource(config).load().getFirst();
        String source = imported ? "ssh-config" : "internal";
        var server = new Server(host.toProfile(null), !imported, source);
        var settings = ApplicationSettings.defaults();
        var fixture = new MainWindowConfigurationController() {
            @Override public void saveSettings(JFrame frame) { throw new AssertionError("Unexpected write"); }
            @Override public void refreshCurrentWorkspace(JFrame frame) { }
            @Override public void selectedNodeChanged() { }
            @Override public TerminalPreferences ancestorTerminalPreferences(GroupConfigurationModel group) { return settings.terminalPreferences(); }
            @Override public TerminalPreferences ancestorTerminalPreferences(ServerConfigurationModel server) { return settings.terminalPreferences(); }
            @Override public EffectiveConnectionSettings ancestorEffectiveSettings(ServerConfigurationModel server) {
                return EffectiveConnectionSettings.resolve(settings, List.<ConnectionGroup>of(), server.profile());
            }
            @Override public EffectiveConnectionExplanation explainEffectiveSettings(ServerConfigurationModel server) {
                return EffectiveConnectionExplainer.explain(settings, List.of(), server.profile(), source,
                        imported ? host : null, false, List.of());
            }
            @Override public boolean canEditTerminalVisual(GroupConfigurationModel group) { return false; }
            @Override public boolean canEditTerminalVisual(ServerConfigurationModel server) { return false; }
            @Override public void saveTerminalVisual(JFrame frame, GroupConfigurationModel group, TerminalVisualPreferences visual) {
                throw new AssertionError("Unexpected write");
            }
            @Override public void saveTerminalVisual(JFrame frame, ServerConfigurationModel server, TerminalVisualPreferences visual) {
                throw new AssertionError("Unexpected write");
            }
            @Override public void openSession(JFrame frame, ServerConfigurationModel server) { throw new AssertionError("Unexpected launch"); }
            @Override public void openSftpTransfer(JFrame frame, ServerConfigurationModel server) { throw new AssertionError("Unexpected transfer"); }
        };
        var factory = new MainWindowConfigurationPanelFactory(new ConfigurationPanelAssembler(AppConfigurationTabModule.standardContributions()));
        var frame = new JFrame("Effective settings fixture");
        frame.add(imported ? factory.virtualServerPanel(frame, server, fixture) : factory.serverPanel(frame, server, fixture));
        frame.setSize(width, 580);
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
        try {
            UIManager.setLookAndFeel(previousLookAndFeel);
        } catch (javax.swing.UnsupportedLookAndFeelException failure) {
            frame.dispose();
            throw new IllegalStateException(failure);
        }
        return frame;
    }

    private static void saveEvidence(Container component, String name) throws Exception {
        var image = new BufferedImage(component.getWidth(), component.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            component.printAll(graphics);
        } finally {
            graphics.dispose();
        }
        var directory = Files.createDirectories(Path.of("build", "reports", "effective-settings"));
        ImageIO.write(image, "png", directory.resolve(name + ".png").toFile());
    }

    private static <T extends Component> T first(Component parent, Class<T> type) {
        return descendants(parent).filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static Stream<Component> descendants(Component component) {
        return component instanceof Container container
                ? Stream.concat(Stream.of(component), Stream.of(container.getComponents()).flatMap(EffectiveSettingsAcceptanceTest::descendants))
                : Stream.of(component);
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        SwingUtilities.invokeLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    private record Server(SavedServerProfile profile, boolean persisted, String sourceId) implements ServerConfigurationModel {
        @Override public void profile(SavedServerProfile profile) { throw new AssertionError("Unexpected profile mutation"); }
    }
}
