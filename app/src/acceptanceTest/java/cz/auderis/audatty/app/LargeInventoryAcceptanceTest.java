package cz.auderis.audatty.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.inject.Guice;
import cz.auderis.audatty.app.gui.connection.ConnectionInventory;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.InventoryQuery;
import cz.auderis.audatty.settings.SavedInventoryView;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class LargeInventoryAcceptanceTest {
    private static final int LOCAL_ROWS = 900;
    private static final int SSH_ALIAS_GROUPS = 300;
    private static final int FILE_ROWS = 500;
    private static final int TOTAL = LOCAL_ROWS + 2 * SSH_ALIAS_GROUPS + FILE_ROWS;
    private static final String MANAGED = MainWindowFactory.FILE_INVENTORY_ID;
    private static final String TARGET = "deploy-east";
    private static final String TAG = "production";
    private static final Path REPORT = Path.of("build", "reports", "connection-inventory");

    @TempDir Path home;

    @Test
    void filtersAndRevealsTheExactKeyboardSelectedProfileAcrossTwoThousandEntries() throws Exception {
        String previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        var frame = new AtomicReference<JFrame>();
        try {
            var sshConfig = prepareFixture();
            var originalSsh = Files.readAllBytes(sshConfig);
            var injector = Guice.createInjector(new AudattyModule(home.resolve(".audatty")));
            seedOrganization(injector.getInstance(ApplicationSettingsStore.class));
            long startup = System.nanoTime();
            SwingTestSupport.runOnEdtAndWait(() -> {
                injector.getInstance(LookAndFeelInstaller.class).install();
                var owner = injector.getInstance(MainWindowFactory.class).create();
                frame.set(owner);
                owner.setVisible(true);
            });
            var owner = frame.get();
            awaitFileProfiles(owner);
            long startupMillis = elapsed(startup);

            SwingTestSupport.runOnEdtAndWait(() -> {
                long open = System.nanoTime();
                GuiWorkspaceFixture.menuItem(owner, "Find Saved Connections…").doClick(0);
                var finder = Arrays.stream(owner.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                        .filter(dialog -> dialog.isShowing() && dialog.getTitle().equals("Find Saved Connections"))
                        .findFirst().orElseThrow();
                long openMillis = elapsed(open);
                var query = visible(finder, JTextField.class);
                var results = visible(finder, JList.class);
                var tag = visible(finder, JComboBox.class);
                awaitRows(results, TOTAL);
                assertThat(results.getModel().getSize()).isEqualTo(TOTAL);

                long filter = System.nanoTime();
                query.setText(TARGET);
                awaitRows(results, 3);
                long filterMillis = elapsed(filter);
                assertThat(results.getModel().getSize()).isEqualTo(3);
                press(query, KeyEvent.VK_DOWN);
                assertThat(results.getSelectedValue()).isInstanceOfSatisfying(ConnectionInventory.Result.class, row -> {
                    assertThat(row.identity()).isEqualTo(new ProfileIdentity("internal", TARGET));
                    assertThat(row.groups()).contains("Operations", "East");
                });
                press(query, KeyEvent.VK_UP);
                assertThat(results.getSelectedValue()).isInstanceOfSatisfying(ConnectionInventory.Result.class, row -> {
                    assertThat(row.name()).isEqualTo(TARGET);
                    assertThat(row.identity()).isEqualTo(new ProfileIdentity(MANAGED, TARGET));
                    assertThat(row.destination()).isEqualTo("fixture@managed-target.example:2222");
                    assertThat(row.ambiguous()).isFalse();
                });

                int preferredWidth = finder.getWidth();
                int preferredHeight = finder.getHeight();
                render(finder, "large-preferred.png");
                finder.setSize(570, 330);
                finder.validate();
                assertThat(finder.isResizable()).isTrue();
                components(finder).filter(JButton.class::isInstance).map(JButton.class::cast)
                        .filter(button -> button.getText().equals("Open Session") || button.getText().equals("Close"))
                        .forEach(button -> assertThat(button.getVisibleRect().getSize()).isEqualTo(button.getSize()));
                render(finder, "large-resized.png");

                long scope = System.nanoTime();
                tag.setSelectedIndex(1);
                awaitRows(results, 1);
                long scopeMillis = elapsed(scope);
                assertThat(results.getModel().getSize()).isEqualTo(1);
                assertThat(results.getSelectedValue()).isInstanceOfSatisfying(ConnectionInventory.Result.class, row ->
                        assertThat(row.identity()).isEqualTo(new ProfileIdentity("internal", TARGET)));
                tag.setSelectedIndex(0);
                awaitRows(results, 3);
                press(query, KeyEvent.VK_UP);
                GuiWorkspaceFixture.buttons(finder).filter(button -> "Reveal in Tree".equals(button.getText()))
                        .findFirst().orElseThrow().doClick(0);
                assertThat(finder.isShowing()).isFalse();
                var selected = (DefaultMutableTreeNode) visible(owner, JTree.class).getLastSelectedPathComponent();
                assertThat(selected.getUserObject()).isInstanceOfSatisfying(ServerNode.class, server -> {
                    assertThat(server.sourceId()).isEqualTo(MANAGED);
                    assertThat(server.profile().id()).isEqualTo(TARGET);
                    assertThat(server.profile().host()).isEqualTo("managed-target.example");
                    assertThat(selected.getChildCount()).isZero();
                });
                writeTiming(startupMillis, openMillis, filterMillis, scopeMillis, preferredWidth, preferredHeight);
            });
            assertThat(Files.readAllBytes(sshConfig)).isEqualTo(originalSsh);
        } finally {
            if (frame.get() != null) {
                SwingTestSupport.runOnEdtAndWait(() -> {
                    Arrays.stream(frame.get().getOwnedWindows()).forEach(Window::dispose);
                    frame.get().dispose();
                });
            }
            System.setProperty("user.home", previousHome);
        }
    }

    private static void awaitRows(JList<?> results, int count) {
        if (results.isEnabled() && results.getModel().getSize() == count) {
            return;
        }
        var loop = java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        var timer = new javax.swing.Timer(10, event -> {
            if (results.isEnabled() && results.getModel().getSize() == count || System.nanoTime() >= deadline) {
                loop.exit();
            }
        });
        timer.start();
        try {
            loop.enter();
        } finally {
            timer.stop();
        }
        assertThat(results.isEnabled()).isTrue();
        assertThat(results.getModel().getSize()).isEqualTo(count);
    }

    private Path prepareFixture() throws IOException {
        var mapper = new ObjectMapper();
        Path profile = Files.createDirectories(home.resolve(".audatty"));
        Path sshConfig = Files.createDirectories(home.resolve(".ssh")).resolve("config");
        Path inventory = home.resolve("inventory.json");
        var settings = mapper.readTree("""
                {"applicationName":"Audatty large inventory fixture","lastPort":22,
                 "configurationTree":{"version":2,"sources":[
                   {"id":"internal","name":"Audatty","type":"INTERNAL","enabled":true,"rootGroup":
                     {"id":"root","name":"Connections","groups":[{"id":"ops","name":"Operations","groups":[
                       {"id":"east","name":"East","servers":[]},{"id":"west","name":"West","servers":[]}]}]}},
                   {"id":"ssh-config","name":"OpenSSH config","type":"SSH_CONFIG","enabled":true},
                   {"id":"%s","name":"Managed inventory","type":"FILE_INVENTORY","enabled":true}
                 ]}}
                """.formatted(MANAGED));
        var sources = settings.path("configurationTree").path("sources");
        ((ObjectNode) sources.get(2)).put("location", inventory.toString());
        var localGroups = sources.get(0).path("rootGroup").path("groups").get(0).path("groups");
        for (int index = 0; index < LOCAL_ROWS; index++) {
            String id = index == 0 ? TARGET : numbered("local", index);
            ((ObjectNode) localGroups.get(index % 2)).withArray("servers").addObject()
                    .put("id", id).put("name", id).put("host", id + ".local.example").put("port", 22).put("username", "fixture");
        }
        mapper.writeValue(profile.resolve("settings.json").toFile(), settings);

        var ssh = new StringBuilder();
        for (int index = 0; index < SSH_ALIAS_GROUPS; index++) {
            String name = index == 0 ? TARGET : numbered("ssh", index);
            ssh.append("Host ").append(name).append(' ').append(index == 0 ? "east-shadow" : name + "-alias")
                    .append("\n  HostName ").append(index == 0 ? "external-target" : name)
                    .append(".example\n  User fixture\n");
        }
        Files.writeString(sshConfig, ssh);

        var file = mapper.createObjectNode().put("schemaVersion", 1);
        var profiles = file.putArray("profiles");
        for (int index = 0; index < FILE_ROWS; index++) {
            String id = index == 0 ? TARGET : numbered("file", index);
            String host = index == 0 ? "managed-target.example" : id + ".managed.example";
            profiles.addObject().put("id", id).put("name", id).put("host", host).put("port", 2222).put("account", "fixture")
                    .putObject("metadata").put("inventory.site", "Prague");
        }
        mapper.writeValue(inventory.toFile(), file);
        return sshConfig;
    }

    private static void seedOrganization(ApplicationSettingsStore store) throws IOException {
        var settings = store.load();
        var tree = settings.configurationTree();
        var group = new GroupIdentity("internal", "east");
        var organization = tree.organization().withTag(new TagDefinition(TAG, "Production deployment target", "teal"))
                .editMemberships(TAG, Set.of(), Set.of(group), true, ignored -> false, group::equals);
        var query = new InventoryQuery(Set.of(TAG), null, null, TARGET, null, null, null, null);
        var views = organization.views().withView(new SavedInventoryView("production-deploy", "Production deploy", query))
                .withFavorite(new ProfileIdentity(MANAGED, TARGET), true);
        store.save(settings.withConfigurationTree(tree.withOrganization(organization.withViews(views))));
    }

    private static void awaitFileProfiles(JFrame owner) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        var count = new java.util.concurrent.atomic.AtomicLong();
        do {
            SwingTestSupport.runOnEdtAndWait(() -> {
                var root = (DefaultMutableTreeNode) visible(owner, JTree.class).getModel().getRoot();
                count.set(java.util.Collections.list(root.preorderEnumeration()).stream().map(DefaultMutableTreeNode.class::cast)
                        .map(DefaultMutableTreeNode::getUserObject).filter(ServerNode.class::isInstance)
                        .map(ServerNode.class::cast).filter(server -> server.sourceId().equals(MANAGED)).count());
            });
            if (count.get() == FILE_ROWS) {
                return;
            }
            Thread.sleep(25);
        } while (System.nanoTime() < deadline);
        assertThat(count.get()).as("fresh managed profiles").isEqualTo(FILE_ROWS);
    }

    private static String numbered(String prefix, int index) {
        return String.format(Locale.ROOT, "%s-%04d", prefix, index);
    }

    private static long elapsed(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }

    private static void press(JComponent component, int key) {
        var binding = component.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(key, 0));
        assertThat(binding).isNotNull();
        component.getActionMap().get(binding).actionPerformed(new ActionEvent(component, ActionEvent.ACTION_PERFORMED, ""));
    }

    private static void render(Window window, String file) {
        var image = new BufferedImage(window.getWidth(), window.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            window.printAll(graphics);
            Files.createDirectories(REPORT);
            ImageIO.write(image, "png", REPORT.resolve(file).toFile());
        } catch (IOException failure) {
            throw new AssertionError(failure);
        } finally {
            graphics.dispose();
        }
    }

    private static void writeTiming(long startup, long open, long filter, long scope, int width, int height) {
        try {
            Files.writeString(REPORT.resolve("large-timings.txt"), """
                    Rows total %d, local %d, OpenSSH %d, file %d
                    Startup through fresh inventory %d ms
                    Open finder %d ms
                    Fuzzy filter %d ms
                    Apply tag filter %d ms
                    Preferred %dx%d
                    Resized 570x330
                    """.formatted(TOTAL, LOCAL_ROWS, 2 * SSH_ALIAS_GROUPS, FILE_ROWS, startup, open, filter, scope, width, height));
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private static <T extends Component> T visible(Component root, Class<T> type) {
        return components(root).filter(Component::isShowing).filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Component root) {
        return root instanceof Container container
                ? Stream.concat(Stream.of(root), Arrays.stream(container.getComponents()).flatMap(LargeInventoryAcceptanceTest::components))
                : Stream.of(root);
    }
}
