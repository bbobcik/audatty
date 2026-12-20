package cz.auderis.audatty.app;

import com.google.inject.Guice;
import cz.auderis.audatty.app.gui.connection.ConnectionInventory;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.JButton;
import javax.swing.KeyStroke;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectionInventoryAcceptanceTest {
    @TempDir Path home;

    @Test
    void savesTheAliasViewAndFindsHiddenAliasesByTheirOriginalProfile() throws Exception {
        var previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            prepareProfiles();
            var config = home.resolve(".ssh/config");
            String source = """
                    Host deploy deploy-alias
                      HostName remote.example
                      User remote
                    Host other
                      HostName remote.example
                      User other
                    """;
            Files.writeString(config, source);
            var injector = Guice.createInjector(new AudattyModule(home.resolve(".audatty")));
            var settingsStore = injector.getInstance(ApplicationSettingsStore.class);
            SwingTestSupport.runOnEdtAndWait(() -> {
                injector.getInstance(LookAndFeelInstaller.class).install();
                var owner = injector.getInstance(MainWindowFactory.class).create();
                owner.setVisible(true);
                try {
                    var tree = findComponent(owner, JTree.class);
                    var model = tree.getModel();
                    var root = (DefaultMutableTreeNode) model.getRoot();
                    var group = (DefaultMutableTreeNode) root.getChildAt(1);
                    assertThat(model.getChildCount(group)).isEqualTo(3);
                    tree.setSelectionPath(new TreePath(group.getPath()));
                    var modes = findComponent(owner, JComboBox.class);
                    modes.setSelectedIndex(1);
                    assertThat(model.getChildCount(group)).isEqualTo(2);
                    assertThat(model.getChild(group, 0).toString()).isEqualTo("deploy");
                    assertThat(model.getChild(group, 1).toString()).isEqualTo("other");
                    assertThat(firstAliasOnly(settingsStore)).isTrue();
                    render(owner, "first-alias");

                    GuiWorkspaceFixture.menuItem(owner, "Find Saved Connections…").doClick(0);
                    var dialog = Arrays.stream(owner.getOwnedWindows()).filter(JDialog.class::isInstance)
                            .map(JDialog.class::cast).filter(window -> window.isShowing() && window.getTitle().equals("Find Saved Connections"))
                            .findFirst().orElseThrow();
                    var query = findComponent(dialog, JTextField.class);
                    query.setText("deploy-alias");
                    assertThat(findComponent(dialog, JList.class).getModel().getSize()).isEqualTo(1);
                    GuiWorkspaceFixture.buttons(dialog).filter(button -> "Reveal in Tree".equals(button.getText()))
                            .findFirst().orElseThrow().doClick(0);
                    assertThat(tree.getLastSelectedPathComponent().toString()).isEqualTo("deploy-alias");
                    assertThat(model.getIndexOfChild(group, tree.getLastSelectedPathComponent())).isEqualTo(1);

                    tree.setSelectionPath(new TreePath(group.getPath()));
                    findComponent(owner, JComboBox.class).setSelectedIndex(0);
                    assertThat(model.getChildCount(group)).isEqualTo(3);
                    assertThat(firstAliasOnly(settingsStore)).isFalse();
                    render(owner, "all-aliases");
                } finally {
                    Arrays.stream(owner.getOwnedWindows()).forEach(Window::dispose);
                    owner.dispose();
                }
            });
            assertThat(Files.readString(config)).isEqualTo(source);
        } finally {
            System.setProperty("user.home", previousHome);
        }
    }

    private static <T extends Component> T findComponent(Component root, Class<T> type) {
        return components(root).filter(Component::isShowing).filter(type::isInstance)
                .map(type::cast).findFirst().orElseThrow();
    }

    private static boolean firstAliasOnly(ApplicationSettingsStore store) {
        try {
            return store.load().uiLayoutSettings().showFirstOpenSshAliasOnly();
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test
    void revealsAnExactSameNamedProfileFromTheFinderAfterKeyboardSelection() throws Exception {
        var previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            prepareProfiles();
            var injector = Guice.createInjector(new AudattyModule(home.resolve(".audatty")));
            var store = injector.getInstance(ApplicationSettingsStore.class);
            var settings = store.load();
            assertThat(settings.rootGroup().servers()).hasSize(1);
            var treeSettings = settings.configurationTree();
            var tag = new TagDefinition("reviewed", "Production deployment target", "teal");
            var identity = new ProfileIdentity("internal", settings.rootGroup().servers().getFirst().id());
            var organization = treeSettings.organization().withTag(tag)
                    .editMemberships(tag.id(), Set.of(identity), Set.of(), true, identity::equals, group -> false);
            store.save(settings.withConfigurationTree(treeSettings.withOrganization(organization)));
            SwingTestSupport.runOnEdtAndWait(() -> {
                injector.getInstance(LookAndFeelInstaller.class).install();
                var owner = injector.getInstance(MainWindowFactory.class).create();
                owner.setVisible(true);
                try {
                    var action = GuiWorkspaceFixture.menuItem(owner, "Find Saved Connections…");
                    assertThat(action.getText()).isEqualTo("Find Saved Connections…");
                    assertThat(action.getAccelerator()).isEqualTo(KeyStroke.getKeyStroke(KeyEvent.VK_P,
                            InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
                    action.doClick(0);
                    var dialog = Arrays.stream(owner.getOwnedWindows()).filter(JDialog.class::isInstance)
                            .map(JDialog.class::cast).filter(window -> window.isShowing() && window.getTitle().equals("Find Saved Connections"))
                            .findFirst().orElseThrow();
                    var query = components(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast).findFirst().orElseThrow();
                    var results = components(dialog).filter(JList.class::isInstance).map(JList.class::cast).findFirst().orElseThrow();
                    query.setText("dpl");
                    assertThat(results.getModel().getSize()).isEqualTo(2);
                    var tagFilter = findComponent(dialog, JComboBox.class);
                    tagFilter.setSelectedIndex(1);
                    assertThat(results.getModel().getSize()).isEqualTo(1);
                    assertThat(results.getSelectedValue()).isInstanceOfSatisfying(ConnectionInventory.Result.class,
                            result -> assertThat(result.identity()).isEqualTo(identity));
                    assertThat(dialog.isResizable()).isTrue();
                    render(dialog, "tag-filter-preferred");
                    dialog.setSize(570, 330);
                    dialog.validate();
                    var open = components(dialog).filter(JButton.class::isInstance).map(JButton.class::cast)
                            .filter(button -> button.getText().equals("Open Session")).findFirst().orElseThrow();
                    assertThat(open.getVisibleRect().getSize()).isEqualTo(open.getSize());
                    render(dialog, "tag-filter-resized");
                    tagFilter.setSelectedIndex(0);
                    press(query, KeyEvent.VK_DOWN);
                    assertThat(results.getSelectedValue()).isInstanceOfSatisfying(ConnectionInventory.Result.class, result -> {
                        assertThat(result.key().sourceId()).isEqualTo("ssh-config");
                        assertThat(result.destination()).isEqualTo("remote@remote.example:2222");
                    });
                    render(dialog);
                    GuiWorkspaceFixture.buttons(dialog).filter(button -> "Reveal in Tree".equals(button.getText()))
                            .findFirst().orElseThrow().doClick(0);
                    assertThat(dialog.isShowing()).isFalse();
                    var tree = components(owner).filter(JTree.class::isInstance).map(JTree.class::cast).findFirst().orElseThrow();
                    var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
                    assertThat(node.getUserObject()).isInstanceOfSatisfying(ServerNode.class, server -> {
                        assertThat(server.sourceId()).isEqualTo("ssh-config");
                        assertThat(server.profile().host()).isEqualTo("remote.example");
                        assertThat(node.getChildCount()).isZero();
                    });
                } finally {
                    Arrays.stream(owner.getOwnedWindows()).forEach(Window::dispose);
                    owner.dispose();
                }
            });
        } finally {
            System.setProperty("user.home", previousHome);
        }
    }

    private void prepareProfiles() throws IOException {
        Files.createDirectories(home.resolve(".audatty"));
        Files.createDirectories(home.resolve(".ssh"));
        Files.writeString(home.resolve(".audatty/settings.json"), """
                {
                  "applicationName": "Audatty inventory fixture",
                  "lastPort": 22,
                  "configurationTree": {
                    "version": 2,
                    "sources": [
                      {"id": "internal", "name": "Audatty", "type": "INTERNAL", "enabled": true,
                        "rootGroup": {"id": "root", "name": "Connections", "servers": [
                          {"id": "deploy", "name": "deploy", "host": "local.example", "port": 22, "username": "local"}
                        ]}},
                      {"id": "ssh-config", "name": "OpenSSH config", "type": "SSH_CONFIG", "enabled": true}
                    ]
                  }
                }
                """);
        Files.writeString(home.resolve(".ssh/config"), """
                Host deploy
                  HostName remote.example
                  User remote
                  Port 2222
                """);
    }

    private static void press(JComponent component, int key) {
        var actionKey = component.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(key, 0));
        assertThat(actionKey).isNotNull();
        component.getActionMap().get(actionKey).actionPerformed(new ActionEvent(component, ActionEvent.ACTION_PERFORMED, ""));
    }

    private static void render(JDialog dialog) {
        render(dialog, "duplicate-profile-names");
    }

    private static void render(Window window, String name) {
        window.validate();
        var image = new BufferedImage(window.getWidth(), window.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            window.printAll(graphics);
            var dir = Path.of("build", "reports", "connection-inventory");
            Files.createDirectories(dir);
            ImageIO.write(image, "png", dir.resolve(name + ".png").toFile());
        } catch (IOException error) {
            throw new AssertionError(error);
        } finally {
            graphics.dispose();
        }
    }

    private static Stream<Component> components(Component component) {
        return component instanceof Container container
                ? Stream.concat(Stream.of(component), Arrays.stream(container.getComponents()).flatMap(ConnectionInventoryAcceptanceTest::components))
                : Stream.of(component);
    }
}
