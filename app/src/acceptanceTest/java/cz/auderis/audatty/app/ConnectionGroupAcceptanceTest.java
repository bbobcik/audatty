package cz.auderis.audatty.app;

import com.google.inject.Guice;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.ConfigurationSourceSettings;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.TagDefinition;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JTextArea;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.event.TreeModelEvent;
import javax.swing.event.TreeModelListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectionGroupAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reviewsCancelsAndPersistsMovingAndRemovingNestedGroupsFromTheMenu(boolean failPublication) throws Exception {
        var originalHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            var profileDirectory = Files.createDirectories(home.resolve(".audatty"));
            var sshDirectory = Files.createDirectories(home.resolve(".ssh"));
            var sshConfig = Files.writeString(sshDirectory.resolve("config"), "Host InertAlias\n  HostName inert.example.test\n");
            byte[] originalSshBytes = Files.readAllBytes(sshConfig);
            Files.writeString(profileDirectory.resolve("settings.json"), """
                    {
                      "applicationName": "Audatty group fixture", "lastPort": 22,
                      "rootGroup": {"id":"root", "name":"Connections", "groups": [
                        {"id":"origin", "name":"Origin", "terminalPreferences":{"pastePolicy":"REJECT_MULTILINE"},
                         "authenticationSettings":{"privateKeyFile":"hidden-origin-key"},
                         "groups":[{"id":"nested", "name":"Nested", "servers": [
                           {"id":"profile", "name":"Saved target", "host":"example.test", "port":22}
                         ]}]},
                        {"id":"destination", "name":"Destination", "terminalPreferences":{"pastePolicy":"PASTE_IMMEDIATELY"},
                         "authenticationSettings":{"privateKeyFile":"hidden-destination-key"}}
                      ]}
                    }
                    """);
            var injector = Guice.createInjector(new AudattyModule(profileDirectory));
            var store = injector.getInstance(ApplicationSettingsStore.class);
            var original = store.load();
            var tree = original.configurationTree();
            var nestedGroup = new GroupIdentity("internal", "nested");
            var organization = OrganizationSettings.empty().withTag(new TagDefinition("tag", "Reviewed", "teal"))
                    .editMemberships("tag", Set.of(), Set.of(nestedGroup), true, profile -> false, nestedGroup::equals);
            store.save(original.withConfigurationTree(tree.withSources(List.of(
                    tree.sources().getFirst(), ConfigurationSourceSettings.sshConfig())).withOrganization(organization)));
            var owner = onEdt(() -> {
                injector.getInstance(LookAndFeelInstaller.class).install();
                var frame = injector.getInstance(MainWindowFactory.class).create();
                frame.setVisible(true);
                return frame;
            });
            try {
                assertThat(onEdt(() -> node(owner, "InertAlias").toString())).isEqualTo("InertAlias");
                select(owner, "Nested");
                invokeMenu(owner, "Move to Group…");
                chooseDestination(owner, "Move to Group", "Connections / Destination");
                respondToPreview(owner, "Move connection", "Cancel", "move-cancel",
                        "Origin / Nested", "Destination / Nested", "reject multiline (Origin)",
                        "paste immediately (Destination)", "Different configured key");
                assertThat(onEdt(() -> selected(owner).toString())).isEqualTo("Nested");
                assertThat(onEdt(() -> node(owner, "Nested").getParent().toString())).isEqualTo("Origin");
                assertThat(store.load().rootGroup()).isEqualTo(original.rootGroup());

                if (failPublication) {
                    failNextTreeRemoval(owner);
                }
                invokeMenu(owner, "Move to Group…");
                chooseDestination(owner, "Move to Group", "Connections / Destination");
                respondToPreview(owner, "Move connection", "Move", "move-review",
                        "Profiles affected: 1", "Saved target", "Private key file", "Paste policy");
                if (failPublication) {
                    var recovered = awaitDialog(owner, "Reload connection tree");
                    onEdt(() -> {
                        assertThat(component(recovered, javax.swing.JLabel.class,
                                label -> label.getText() != null && label.getText().contains("connection tree was reloaded")))
                                .isNotNull();
                        button(recovered, "OK").doClick(0);
                        return null;
                    });
                }
                await(() -> onEdt(() -> node(owner, "Nested").getParent().toString().equals("Destination")));
                assertThat(onEdt(() -> selected(owner).toString())).isEqualTo("Nested");
                assertThat(store.load().configurationTree().organization()).isEqualTo(organization);
                assertThat(store.load().rootGroup().groups().get(1).groups()).extracting(ConnectionGroup::id)
                        .containsExactly("nested");

                invokeMenu(owner, "Remove Group…");
                chooseDestination(owner, "Move Group Contents", "Connections");
                respondToPreview(owner, "Remove group", "Remove Group", "remove-review",
                        "Profiles affected: 1", "Saved target", "Destination / Nested", "confirm multiline");
                await(() -> onEdt(() -> node(owner, "Saved target").getParent().toString().equals("Connections")));
                assertThat(onEdt(() -> selected(owner).toString())).isEqualTo("Connections");
                assertThat(store.load().rootGroup().servers()).singleElement().satisfies(profile -> {
                    assertThat(profile.id()).isEqualTo("profile");
                    assertThat(profile.host()).isEqualTo("example.test");
                });
                assertThat(store.load().configurationTree().organization().membershipIndex().groupTags(nestedGroup)).isEmpty();
                assertThat(store.load().configurationTree().organization().tags()).isEqualTo(organization.tags());
                assertThat(Files.readAllBytes(sshConfig)).isEqualTo(originalSshBytes);
            } finally {
                onEdt(() -> {
                    Stream.of(owner.getOwnedWindows()).forEach(Window::dispose);
                    owner.dispose();
                    return null;
                });
            }
        } finally {
            System.setProperty("user.home", originalHome);
        }
    }

    private static void select(JFrame owner, String name) throws Exception {
        onEdt(() -> {
            tree(owner).setSelectionPath(new TreePath(node(owner, name).getPath()));
            return null;
        });
    }

    private static void failNextTreeRemoval(JFrame owner) throws Exception {
        onEdt(() -> {
            var model = tree(owner).getModel();
            model.addTreeModelListener(new TreeModelListener() {
                @Override public void treeNodesChanged(TreeModelEvent event) { }
                @Override public void treeNodesInserted(TreeModelEvent event) { }
                @Override public void treeStructureChanged(TreeModelEvent event) { }

                @Override public void treeNodesRemoved(TreeModelEvent event) {
                    model.removeTreeModelListener(this);
                    throw new IllegalStateException("Synthetic publication failure");
                }
            });
            return null;
        });
    }

    private static void invokeMenu(JFrame owner, String label) throws Exception {
        var item = onEdt(() -> IntStream.range(0, owner.getJMenuBar().getMenuCount())
                .mapToObj(owner.getJMenuBar()::getMenu).flatMap(ConnectionGroupAcceptanceTest::menuItems)
                .filter(candidate -> label.equals(candidate.getText())).findFirst().orElseThrow());
        SwingUtilities.invokeLater(() -> item.doClick(0));
    }

    private static Stream<JMenuItem> menuItems(JMenu menu) {
        return Stream.of(menu.getMenuComponents()).flatMap(component -> {
            if (component instanceof JMenu child) {
                return menuItems(child);
            }
            return component instanceof JMenuItem item ? Stream.of(item) : Stream.empty();
        });
    }

    private static void chooseDestination(JFrame owner, String title, String path) throws Exception {
        var dialog = awaitDialog(owner, title);
        onEdt(() -> {
            assertThat(dialog.isResizable()).isTrue();
            var choices = component(dialog, JComboBox.class, combo -> true);
            int index = IntStream.range(0, choices.getItemCount()).filter(i -> path.equals(choices.getItemAt(i).toString()))
                    .findFirst().orElseThrow();
            choices.setSelectedIndex(index);
            button(dialog, "OK").doClick(0);
            return null;
        });
    }

    private static void respondToPreview(JFrame owner, String title, String response, String evidence,
                                         String... details) throws Exception {
        var dialog = awaitDialog(owner, title);
        onEdt(() -> {
            assertThat(dialog.isResizable()).isTrue();
            var preview = component(dialog, JTextArea.class, area -> true);
            assertThat(preview.getText()).contains(details).doesNotContain("hidden-origin-key", "hidden-destination-key");
            capture(dialog, evidence);
            button(dialog, response).doClick(0);
            return null;
        });
    }

    private static JDialog awaitDialog(JFrame owner, String title) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            var dialog = onEdt(() -> Stream.of(owner.getOwnedWindows()).filter(JDialog.class::isInstance)
                    .map(JDialog.class::cast).filter(window -> window.isShowing() && title.equals(window.getTitle()))
                    .findFirst().orElse(null));
            if (dialog != null) {
                return dialog;
            }
            Thread.sleep(25);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Expected dialog did not appear: " + title);
    }

    private static void await(Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        do {
            if (condition.call()) {
                return;
            }
            Thread.sleep(25);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Reviewed group change did not appear in the tree.");
    }

    private static void capture(Window window, String name) throws IOException {
        var directory = Files.createDirectories(Path.of("build", "reports", "connection-groups"));
        var image = new BufferedImage(window.getWidth(), window.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            window.printAll(graphics);
            ImageIO.write(image, "png", directory.resolve(name + ".png").toFile());
        } finally {
            graphics.dispose();
        }
    }

    private static JTree tree(JFrame owner) {
        return component(owner, JTree.class, Component::isShowing);
    }

    private static DefaultMutableTreeNode node(JFrame owner, String name) {
        var root = (DefaultMutableTreeNode) tree(owner).getModel().getRoot();
        return java.util.Collections.list(root.preorderEnumeration()).stream().map(DefaultMutableTreeNode.class::cast)
                .filter(node -> name.equals(node.toString())).findFirst().orElseThrow();
    }

    private static DefaultMutableTreeNode selected(JFrame owner) {
        return (DefaultMutableTreeNode) tree(owner).getLastSelectedPathComponent();
    }

    private static JButton button(Component root, String label) {
        return component(root, JButton.class, button -> label.equals(button.getText()));
    }

    private static <T extends Component> T component(Component parent, Class<T> type, Predicate<T> match) {
        return components(parent).filter(type::isInstance).map(type::cast).filter(match).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Component component) {
        return component instanceof Container container
                ? Stream.concat(Stream.of(component), Stream.of(container.getComponents()).flatMap(ConnectionGroupAcceptanceTest::components))
                : Stream.of(component);
    }

    private static <T> T onEdt(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        SwingUtilities.invokeLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }
}
