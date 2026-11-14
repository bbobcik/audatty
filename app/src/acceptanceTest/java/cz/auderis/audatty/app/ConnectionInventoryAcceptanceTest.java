package cz.auderis.audatty.app;

import com.google.inject.Guice;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.tree.DefaultMutableTreeNode;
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
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectionInventoryAcceptanceTest {
    @TempDir Path home;

    @Test
    void opensAnExactSameNamedProfileFromTheProductionMenuWithKeyboardActions() throws Exception {
        var previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            prepareProfiles();
            var injector = Guice.createInjector(new AudattyModule(home.resolve(".audatty")));
            assertThat(injector.getInstance(ApplicationSettingsStore.class).load().rootGroup().servers()).hasSize(1);
            SwingTestSupport.runOnEdtAndWait(() -> {
                injector.getInstance(LookAndFeelInstaller.class).install();
                var owner = injector.getInstance(MainWindowFactory.class).create();
                owner.setVisible(true);
                try {
                    var action = owner.getJMenuBar().getMenu(0).getItem(0);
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
                    press(query, KeyEvent.VK_DOWN);
                    assertThat(results.getSelectedValue()).isInstanceOfSatisfying(ConnectionInventory.Result.class, result -> {
                        assertThat(result.key().sourceId()).isEqualTo("ssh-config");
                        assertThat(result.destination()).isEqualTo("remote@remote.example:2222");
                    });
                    render(dialog);
                    query.postActionEvent();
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
        var image = new BufferedImage(dialog.getWidth(), dialog.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            dialog.printAll(graphics);
            var dir = Path.of("build", "reports", "connection-inventory");
            Files.createDirectories(dir);
            ImageIO.write(image, "png", dir.resolve("duplicate-profile-names.png").toFile());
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
