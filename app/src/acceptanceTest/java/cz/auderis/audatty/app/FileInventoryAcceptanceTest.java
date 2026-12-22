package cz.auderis.audatty.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.util.Modules;
import cz.auderis.audatty.app.gui.connection.FileInventorySources;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.text.JTextComponent;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class FileInventoryAcceptanceTest {
    private static final String SOURCE_ID = "file-inventory";
    private static final String PROFILE_NAME = "Managed backup gateway";
    private static final String RAW_VALUE = "raw-diagnostic-fixture-8a6e";

    @TempDir Path home;

    @Test
    void shouldKeepAnInvalidPathEditable() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("Unexpected connection");
        })) {
            byte[] before = Files.readAllBytes(app.settingsFile);
            javax.swing.SwingUtilities.invokeLater(() -> GuiWorkspaceFixture.menuItem(app.frame, "File Inventory…").doClick(0));
            app.answer(app.dialog("File Inventory"), "Choose File…");
            var picker = app.dialog("Choose File Inventory");
            GuiWorkspaceFixture.edt(() -> visible(picker, JTextField.class).setText("relative-inventory.json"));
            app.answer(picker, "OK");
            GuiWorkspaceFixture.await(() -> text(picker).contains("Enter an absolute path"));
            assertThat(GuiWorkspaceFixture.edt(() -> visible(picker, JTextField.class).getText())).isEqualTo("relative-inventory.json");
            assertThat(GuiWorkspaceFixture.edt(picker::isShowing)).isTrue();
            assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(before);
            app.answer(picker, "Cancel");
        }
    }

    @Test
    void refreshesAndReopensCachedRowsWithoutAdmittingConnections() throws Exception {
        var previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        var attempts = new AtomicInteger();
        Path inventory = home.resolve("inventory.json");
        JFrame window = null;
        try {
            seedSettings(inventory);
            writeInventory(inventory, "fixture.example", PROFILE_NAME);
            window = openWindow(attempts);
            JFrame first = window;
            await(() -> managedNames(first).equals(List.of(PROFILE_NAME)));
            assertThat(onEdt(() -> managed(first).getFirst().profile().host())).isEqualTo("fixture.example");
            render(first, "fresh");

            Files.writeString(inventory, "{\"schemaVersion\":1,\"profiles\":[" + RAW_VALUE + "]}");
            openInventoryControls(first);
            var controls = awaitDialog(first, "File Inventory");
            onEdt(() -> button(controls, "Refresh").doClick(0));
            await(() -> managed(first).getFirst().inventoryTarget().state() == FileInventorySources.State.STALE);
            openInventoryControls(first);
            var refreshedControls = awaitDialog(first, "File Inventory");
            assertThat(onEdt(() -> text(refreshedControls)).toLowerCase(Locale.ROOT)).contains("stale", "last successful read");
            assertThat(onEdt(() -> text(refreshedControls))).contains("Refresh", "UTF-8 JSON").doesNotContain(RAW_VALUE);
            render(refreshedControls, "stale-diagnostic");
            dispose(first);
            window = null;

            Files.delete(inventory);
            window = openWindow(attempts);
            JFrame restarted = window;
            await(() -> managedNames(restarted).equals(List.of(PROFILE_NAME)));
            assertThat(onEdt(() -> managed(restarted).getFirst().profile().host())).isEqualTo("fixture.example");

            onEdtLater(() -> menuItem(restarted, "Find Saved Connections…").doClick(0));
            var finder = awaitDialog(restarted, "Find Saved Connections");
            onEdt(() -> {
                visible(finder, JTextField.class).setText(PROFILE_NAME);
                assertThat(visible(finder, JList.class).getModel().getSize()).isEqualTo(1);
            });
            render(finder, "offline-browsing");
            assertThat(onEdt(() -> button(finder, "Open Session").isEnabled())).isFalse();
            assertThat(onEdt(() -> button(finder, "Open Session").getToolTipText())).contains("Refresh the inventory");
            assertThat(attempts).hasValue(0);
            onEdt(finder::dispose);

            writeInventory(inventory, "replacement.example", "Replacement gateway");
            openInventoryControls(restarted);
            var retry = awaitDialog(restarted, "File Inventory");
            onEdt(() -> button(retry, "Refresh").doClick(0));
            await(() -> managedNames(restarted).equals(List.of("Replacement gateway")));
            assertThat(onEdt(() -> managed(restarted).getFirst().profile().host())).isEqualTo("replacement.example");
        } finally {
            if (window != null) {
                dispose(window);
            }
            System.setProperty("user.home", previousHome);
        }
    }

    @Test
    void opensTheSelectedDirectEndpointWithLocallyEnteredAuthentication() throws Exception {
        var previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        var calls = new LinkedBlockingQueue<Endpoint>();
        SshShellSessionConnector connector = (parameters, size, listener) -> {
            calls.add(new Endpoint(parameters.host(), parameters.port(), parameters.username(),
                    parameters.authentication() instanceof SshAuthentication.Password, parameters.reviewedRoute() == null));
            throw new IOException("End of disposable connection fixture");
        };
        JFrame window = null;
        try {
            Path inventory = home.resolve("inventory.json");
            seedSettings(inventory);
            writeInventory(inventory, "fixture.example", PROFILE_NAME);
            window = openWindow(connector);
            JFrame frame = window;
            await(() -> managedNames(frame).equals(List.of(PROFILE_NAME)));

            onEdtLater(() -> menuItem(frame, "Find Saved Connections…").doClick(0));
            var finder = awaitDialog(frame, "Find Saved Connections");
            onEdt(() -> visible(finder, JTextField.class).setText(PROFILE_NAME));
            onEdtLater(() -> button(finder, "Open Session").doClick(0));
            JDialog password = awaitDialog(frame, "SSH Password");
            assertThat(onEdt(() -> text(password))).contains("fixture@fixture.example");
            assertThat(calls).isEmpty();
            assertThat(onEdt(() -> java.util.Arrays.stream(frame.getOwnedWindows()).noneMatch(child ->
                    child instanceof JDialog dialog && child.isShowing() && "Open Saved Connection".equals(dialog.getTitle())))).isTrue();
            onEdt(() -> {
                visible(password, JPasswordField.class).setText("disposable-fixture-password");
                button(password, "OK").doClick(0);
            });
            assertThat(calls.poll(8, TimeUnit.SECONDS)).isEqualTo(new Endpoint("fixture.example", 2222, "fixture", true, true));
        } finally {
            if (window != null) {
                dispose(window);
            }
            System.setProperty("user.home", previousHome);
        }
    }

    @Test
    void exportsTickedProfilesToAReadableFile() throws Exception {
        var previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        JFrame window = null;
        try {
            Path inventory = home.resolve("inventory.json");
            Path exported = home.resolve("exported.json");
            seedSettings(inventory);
            var mapper = new ObjectMapper();
            Path settingsFile = home.resolve(".audatty").resolve("settings.json");
            var settings = mapper.readTree(settingsFile.toFile());
            ((com.fasterxml.jackson.databind.node.ObjectNode) settings.path("configurationTree").path("sources").get(0))
                    .set("rootGroup", mapper.readTree("""
                            {"id":"root","name":"Connections","groups":[
                              {"id":"web","name":"Web servers","servers":[
                                {"id":"web-01","name":"Web 01","host":"web01.example.test","port":22,"username":"operator"},
                                {"id":"web-02","name":"Web 02","host":"web02.example.test","port":22,"username":"operator"}]},
                              {"id":"db","name":"Databases","servers":[
                                {"id":"db-01","name":"Orders database","host":"[::1]","port":22,"username":"operator"}]}]}
                            """));
            mapper.writeValue(settingsFile.toFile(), settings);
            Files.writeString(inventory, """
                    {"schemaVersion":1,"profiles":[
                      {"id":"gateway","name":"Gateway","host":"gateway.example.test","port":22},
                      {"id":"backup","name":"Backup","host":"backup.example.test","port":22}]}
                    """);
            window = openWindow(new AtomicInteger());
            JFrame frame = window;
            await(() -> managedNames(frame).size() == 2);

            openInventoryControls(frame);
            var controls = awaitDialog(frame, "File Inventory");
            await(() -> text(controls).contains("Current"));
            render(controls, "controls");
            onEdtLater(() -> button(controls, "Export Profiles…").doClick(0));

            var export = awaitDialog(frame, "Export Profiles");
            assertThat(onEdt(() -> button(export, "Export…").isEnabled())).isFalse();
            onEdt(() -> {
                var tree = visible(export, JTree.class);
                tree.setSelectionRow(0);
                tree.getActionMap().get("tick").actionPerformed(null);
            });
            onEdtLater(() -> button(export, "Export…").doClick(0));
            chooseExportFile(frame, exported);
            await(() -> text(export).contains("Orders database"));
            render(export, "export-refused");
            assertThat(exported).doesNotExist();

            onEdt(() -> {
                var tree = visible(export, JTree.class);
                var databases = java.util.stream.IntStream.range(0, tree.getRowCount())
                        .filter(row -> tree.getPathForRow(row).getLastPathComponent().toString().equals("Databases"))
                        .findFirst().orElseThrow();
                tree.setSelectionRow(databases);
                tree.getActionMap().get("tick").actionPerformed(null);
            });
            render(export, "export-partly-ticked");
            onEdtLater(() -> button(export, "Export…").doClick(0));
            chooseExportFile(frame, exported);
            var done = awaitMatchingDialog(frame, dialog -> text(dialog).contains("Profiles exported: 2"));
            render(done, "export-done");
            onEdt(() -> button(done, "OK").doClick(0));

            assertThat(new cz.auderis.audatty.settings.inventory.FileInventoryReader()
                    .read(exported, java.time.Instant.EPOCH).profiles())
                    .extracting(profile -> profile.id() + "@" + profile.account())
                    .containsExactly("web-01@operator", "web-02@operator");
        } finally {
            if (window != null) {
                dispose(window);
            }
            System.setProperty("user.home", previousHome);
        }
    }

    private static void chooseExportFile(JFrame frame, Path target) throws InterruptedException {
        var dialog = awaitMatchingDialog(frame, candidate -> components(candidate)
                .anyMatch(javax.swing.JFileChooser.class::isInstance));
        onEdt(() -> {
            var chooser = visible(dialog, javax.swing.JFileChooser.class);
            chooser.setSelectedFile(target.toFile());
            chooser.approveSelection();
        });
    }

    private record Endpoint(String host, int port, String account, boolean password, boolean direct) {}

    private void seedSettings(Path inventory) throws IOException {
        Path profile = Files.createDirectories(home.resolve(".audatty"));
        Files.createDirectories(home.resolve(".ssh"));
        var mapper = new ObjectMapper();
        var settings = mapper.readTree("""
                {"applicationName":"Audatty file inventory fixture","lastPort":22,
                 "configurationTree":{"version":2,"sources":[
                   {"id":"internal","name":"Audatty","type":"INTERNAL","enabled":true,
                    "rootGroup":{"id":"root","name":"Connections"}},
                   {"id":"file-inventory","name":"File inventory","type":"FILE_INVENTORY","enabled":true}
                 ]}}
                """);
        ((com.fasterxml.jackson.databind.node.ObjectNode) settings.path("configurationTree").path("sources").get(1))
                .put("location", inventory.toString());
        mapper.writeValue(profile.resolve("settings.json").toFile(), settings);
    }

    private JFrame openWindow(AtomicInteger attempts) {
        return openWindow((parameters, size, listener) -> {
            attempts.incrementAndGet();
            throw new IOException("Unexpected connector call in offline inventory acceptance");
        });
    }

    private JFrame openWindow(SshShellSessionConnector connector) {
        var injector = Guice.createInjector(Modules.override(new AudattyModule(home.resolve(".audatty")))
                .with(new AbstractModule() {
                    @Override protected void configure() {
                        bind(SshShellSessionConnector.class).toInstance(connector);
                    }
                }));
        return onEdt(() -> {
            injector.getInstance(LookAndFeelInstaller.class).install();
            JFrame window = injector.getInstance(MainWindowFactory.class).create();
            window.setVisible(true);
            return window;
        });
    }

    private static void writeInventory(Path inventory, String host, String name) throws IOException {
        Files.writeString(inventory, """
                {"schemaVersion":1,"profiles":[{"id":"gateway","name":"%s","host":"%s","port":2222,"account":"fixture"}]}
                """.formatted(name, host));
    }

    private static void openInventoryControls(JFrame owner) {
        onEdtLater(() -> menuItem(owner, "File Inventory…").doClick(0));
    }

    private static List<String> managedNames(JFrame owner) {
        return managed(owner).stream().map(server -> server.profile().name()).toList();
    }

    private static List<ServerNode> managed(JFrame owner) {
        var root = (DefaultMutableTreeNode) visible(owner, JTree.class).getModel().getRoot();
        return java.util.Collections.list(root.depthFirstEnumeration()).stream().map(DefaultMutableTreeNode.class::cast)
                .map(DefaultMutableTreeNode::getUserObject).filter(ServerNode.class::isInstance).map(ServerNode.class::cast)
                .filter(server -> server.sourceId().equals(SOURCE_ID)).toList();
    }

    private static JMenuItem menuItem(JFrame owner, String label) {
        var bar = owner.getJMenuBar();
        for (int index = 0; index < bar.getMenuCount(); index++) {
            JMenu menu = bar.getMenu(index);
            for (int item = 0; item < menu.getItemCount(); item++) {
                JMenuItem entry = menu.getItem(item);
                if (entry != null && label.equals(entry.getText())) {
                    return entry;
                }
            }
        }
        throw new AssertionError("Missing menu command " + label);
    }

    private static JDialog awaitDialog(JFrame owner, String title) throws InterruptedException {
        return awaitMatchingDialog(owner, dialog -> dialog.getTitle().equals(title));
    }

    private static JDialog awaitMatchingDialog(JFrame owner, java.util.function.Predicate<JDialog> match) throws InterruptedException {
        var shown = new AtomicReference<JDialog>();
        await(() -> {
            shown.set(windows(owner).filter(Window::isShowing).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                    .filter(match).findFirst().orElse(null));
            return shown.get() != null;
        });
        return shown.get();
    }

    private static void await(Supplier<Boolean> condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(8).toNanos();
        while (System.nanoTime() < deadline) {
            if (onEdt(condition)) {
                return;
            }
            Thread.sleep(35);
        }
        assertThat(onEdt(condition)).as("expected inventory state on the desktop").isTrue();
    }

    private static JButton button(Window window, String label) {
        return components(window).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> label.equals(button.getText())).findFirst().orElseThrow();
    }

    private static <T extends Component> T visible(Component root, Class<T> type) {
        return components(root).filter(type::isInstance).filter(Component::isShowing).map(type::cast).findFirst().orElseThrow();
    }

    private static String text(Window window) {
        return components(window).map(component -> switch (component) {
            case JLabel label -> label.getText();
            case JTextComponent field -> field.getText();
            case AbstractButton control -> control.getText();
            default -> "";
        }).filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining("\n"));
    }

    private static Stream<Component> components(Component root) {
        return root instanceof Container container ? Stream.concat(Stream.of(root),
                Arrays.stream(container.getComponents()).flatMap(FileInventoryAcceptanceTest::components)) : Stream.of(root);
    }

    private static Stream<Window> windows(Window owner) {
        return Stream.concat(Stream.of(owner), Arrays.stream(owner.getOwnedWindows()).flatMap(FileInventoryAcceptanceTest::windows));
    }

    private static void render(Window window, String step) {
        onEdt(() -> {
            var scale = window.getGraphicsConfiguration().getDefaultTransform();
            var image = new BufferedImage((int) Math.round(window.getWidth() * scale.getScaleX()),
                    (int) Math.round(window.getHeight() * scale.getScaleY()), BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            graphics.scale(scale.getScaleX(), scale.getScaleY());
            try {
                window.printAll(graphics);
                Path output = Path.of("build", "reports", "connection-inventory", "file-inventory");
                Files.createDirectories(output);
                ImageIO.write(image, "png", output.resolve(step + ".png").toFile());
            } catch (IOException failure) {
                throw new AssertionError(failure);
            } finally {
                graphics.dispose();
            }
        });
    }

    private static void dispose(Window owner) {
        onEdt(() -> windows(owner).toList().reversed().forEach(Window::dispose));
    }

    private static void onEdt(Runnable action) {
        SwingTestSupport.runOnEdtAndWait(action);
    }

    private static <T> T onEdt(Supplier<T> action) {
        var result = new AtomicReference<T>();
        onEdt(() -> { result.set(action.get()); });
        return result.get();
    }

    private static void onEdtLater(Runnable action) {
        javax.swing.SwingUtilities.invokeLater(action);
    }
}
