package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.util.Modules;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SftpTransferService;

import javax.swing.AbstractButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class GuiWorkspaceFixture implements AutoCloseable {
    final MainWindowFactory factory;
    final JFrame frame;
    final Path settingsFile;
    private final String previousHome;

    GuiWorkspaceFixture(Path home, SshShellSessionConnector connector) throws IOException {
        this(home, connector, null);
    }

    GuiWorkspaceFixture(Path home, SshShellSessionConnector connector,
                        java.util.function.Supplier<cz.auderis.audatty.app.gui.shell.DisplaySetup> sampler) throws IOException {
        this(home, connector, sampler, null);
    }

    GuiWorkspaceFixture(Path home, SshShellSessionConnector connector, Supplier<DisplaySetup> sampler,
                        Supplier<List<DisplayObservation>> displays) throws IOException {
        this(home, connector, sampler, displays, null);
    }

    GuiWorkspaceFixture(Path home, SshShellSessionConnector connector, Supplier<DisplaySetup> sampler,
                        Supplier<List<DisplayObservation>> displays, SftpTransferService transfers) throws IOException {
        this(home, connector, sampler, displays, transfers, null);
    }

    static GuiWorkspaceFixture probing(Path home, SshShellSessionConnector connector,
                                       cz.auderis.audatty.ssh.probe.SshProbeExecutor probes) throws IOException {
        return new GuiWorkspaceFixture(home, connector, null, null, null, probes);
    }

    private GuiWorkspaceFixture(Path home, SshShellSessionConnector connector, Supplier<DisplaySetup> sampler,
                                Supplier<List<DisplayObservation>> displays, SftpTransferService transfers,
                                cz.auderis.audatty.ssh.probe.SshProbeExecutor probes) throws IOException {
        previousHome = System.setProperty("user.home", home.toString());
        Path profile = Files.createDirectories(home.resolve(".audatty"));
        settingsFile = profile.resolve("settings.json");
        if (!Files.exists(settingsFile)) Files.writeString(settingsFile, """
                {"applicationName":"Audatty fixture","lastPort":22,"configurationTree":{"version":2,"sources":[
                  {"id":"internal","name":"Audatty","type":"INTERNAL","enabled":true,
                    "rootGroup":{"id":"root","name":"Connections","servers":[
                      {"id":"gateway","name":"Gateway","host":"gateway.example.test","port":22,
                        "username":"operator","authentication":"KEYBOARD_INTERACTIVE"},
                      {"id":"staging","name":"Staging","host":"staging.example.test","port":22,
                        "username":"operator","authentication":"KEYBOARD_INTERACTIVE"}]}}]}}
                """);
        try {
            var injector = Guice.createInjector(Modules.override(new AudattyModule(profile)).with(new AbstractModule() {
                @Override protected void configure() {
                    bind(SshShellSessionConnector.class).toInstance(connector);
                    if (transfers != null) bind(SftpTransferService.class).toInstance(transfers);
                    if (probes != null) bind(cz.auderis.audatty.ssh.probe.SshProbeExecutor.class).toInstance(probes);
                }
            }));
            factory = injector.getInstance(MainWindowFactory.class);
            frame = edt(() -> {
                injector.getInstance(LookAndFeelInstaller.class).install();
                JFrame window = displays != null ? factory.create(sampler, displays)
                        : sampler == null ? factory.create() : factory.create(sampler);
                return window;
            });
            var inventory = edt(factory::startupDisplayInventory).join();
            edt(() -> {
                factory.restoreStartupPosition(inventory);
                frame.setVisible(true);
            });
        } catch (RuntimeException | Error failure) {
            restoreHome();
            throw failure;
        }
    }

    void open(String profileId) {
        edt(() -> factory.openSession(frame, profile(profileId)));
    }

    ServerNode profile(String id) {
        return factory.findServerById(id).orElseThrow();
    }

    void useFixturePublicKey(String profileId) {
        edt(() -> {
            var node = profile(profileId);
            var profile = node.profile();
            node.profile(new SavedServerProfile(profile.id(), profile.name(), profile.host(), profile.port(), profile.username(),
                    SavedServerAuthentication.PUBLIC_KEY, "fixture-key", "", profile.terminalPreferences()));
        });
    }

    void replaceFixtureHost(String profileId) {
        edt(() -> {
            var node = profile(profileId);
            var profile = node.profile();
            node.profile(new SavedServerProfile(profile.id(), profile.name(), "replaced.example.test", profile.port(),
                    profile.username(), profile.authentication(), profile.privateKeyFile(), profile.startupCommand(),
                    profile.terminalPreferences()));
        });
    }

    void select(ServerNode node) {
        edt(() -> factory.connectionTree.setSelectionPath(new TreePath(factory.findNode(node).getPath())));
    }

    void clickLater(String action) {
        SwingUtilities.invokeLater(() -> buttons(frame).filter(b -> b.isShowing() && b.isEnabled()
                        && (action.equals(b.getText()) || action.equals(b.getAccessibleContext().getAccessibleName())))
                .findFirst().orElseThrow().doClick(0));
    }

    JDialog dialog(String title) throws InterruptedException {
        await(() -> showingDialog(title) != null);
        return edt(() -> showingDialog(title));
    }

    void answer(JDialog dialog, String button) {
        SwingUtilities.invokeLater(() -> buttons(dialog).filter(b -> button.equals(b.getText()))
                .findFirst().orElseThrow().doClick(0));
    }

    private JDialog showingDialog(String title) {
        return Arrays.stream(frame.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(d -> d.isShowing() && title.equals(d.getTitle())).findFirst().orElse(null);
    }

    Stream<ActiveSessionNode> sessions() {
        var root = (DefaultMutableTreeNode) factory.connectionTree.getModel().getRoot();
        return Collections.list(root.depthFirstEnumeration()).stream().map(DefaultMutableTreeNode.class::cast)
                .map(DefaultMutableTreeNode::getUserObject).filter(ActiveSessionNode.class::isInstance)
                .map(ActiveSessionNode.class::cast);
    }

    static Stream<Component> children(Component component) {
        return component instanceof Container container
                ? Stream.concat(Stream.of(component), Arrays.stream(container.getComponents()).flatMap(GuiWorkspaceFixture::children))
                : Stream.of(component);
    }

    static Stream<AbstractButton> buttons(Component root) {
        return children(root).filter(AbstractButton.class::isInstance).map(AbstractButton.class::cast);
    }

    static JMenuItem menuItem(JFrame frame, String name) {
        for (int index = 0; index < frame.getJMenuBar().getMenuCount(); index++) {
            var item = findMenuItem(frame.getJMenuBar().getMenu(index), name);
            if (item != null) return item;
        }
        throw new IllegalArgumentException("Missing menu item " + name);
    }

    private static JMenuItem findMenuItem(JMenu menu, String name) {
        for (int index = 0; index < menu.getItemCount(); index++) {
            var item = menu.getItem(index);
            if (item == null) continue;
            if (name.equals(item.getText())) return item;
            if (item instanceof JMenu submenu) {
                var match = findMenuItem(submenu, name);
                if (match != null) return match;
            }
        }
        return null;
    }

    /** The label texts of a dialog as one line, because an option pane wraps a long message into several labels. */
    static String labelText(JDialog dialog) {
        return children(dialog).filter(JLabel.class::isInstance).map(label -> ((JLabel) label).getText())
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining(" ")).replaceAll("\\s+", " ");
    }

    /**
     * Skips a test that depends on a window manager, as on a bare Xvfb display. Without one, X leaves no window focused
     * after a dialog closes and nothing maximizes windows or keeps them on top; the missing maximize support reveals it.
     */
    static void assumeWindowManager() {
        assumeTrue(java.awt.Toolkit.getDefaultToolkit().isFrameStateSupported(java.awt.Frame.MAXIMIZED_BOTH),
                "Needs a window manager; start one, for example openbox, on the test display");
    }

    static void await(BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        do {
            if (edt(condition::getAsBoolean)) return;
            Thread.sleep(20);
        } while (System.nanoTime() < end);
        assertThat(edt(condition::getAsBoolean)).as("expected desktop state").isTrue();
    }

    static void edt(Runnable action) {
        edt(() -> { action.run(); return null; });
    }

    static <T> T edt(Callable<T> action) {
        var task = new FutureTask<>(action);
        try {
            if (SwingUtilities.isEventDispatchThread()) task.run();
            else SwingUtilities.invokeAndWait(task);
            return task.get(10, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    @Override public void close() {
        try {
            edt(() -> {
                sessions().toList().forEach(factory::closeSession);
                for (Window child : frame.getOwnedWindows()) child.dispose();
                frame.dispose();
            });
            // Let windowClosed handlers queue their final writes before JUnit removes the profile.
            edt(factory::pendingLayoutWrites).orTimeout(10, TimeUnit.SECONDS).join();
        } finally {
            restoreHome();
        }
    }

    private void restoreHome() {
        if (previousHome == null) System.clearProperty("user.home");
        else System.setProperty("user.home", previousHome);
    }
}
