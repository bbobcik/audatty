package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ConnectionInventory;
import cz.auderis.audatty.app.gui.connection.TagRelationshipsDialog;

import com.google.inject.Guice;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.TagReference;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.MenuSelectionManager;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class InventoryViewsAcceptanceTest {
    @TempDir Path home;

    @Test
    void savesAndReopensAViewAndReviewsTagRemovalWithExplicitRepair() throws Exception {
        String previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            prepareProfiles();
            var injector = Guice.createInjector(new AudattyModule(home.resolve(".audatty")));
            var store = injector.getInstance(ApplicationSettingsStore.class);
            var initial = store.load();
            var organization = initial.configurationTree().organization()
                    .withTag(new TagDefinition("reviewed", "Reviewed host", null))
                    .editMemberships("reviewed", Set.of(new ProfileIdentity("internal", "deploy")), Set.of(), true,
                            profile -> true, group -> false);
            var missing = new ProfileIdentity("inventory-offline", "deploy");
            organization = organization.withViews(organization.views().withFavorite(missing, true));
            store.save(initial.withConfigurationTree(initial.configurationTree().withOrganization(organization)));

            SwingTestSupport.runOnEdtAndWait(() -> {
                injector.getInstance(LookAndFeelInstaller.class).install();
                var owner = injector.getInstance(MainWindowFactory.class).create();
                owner.setVisible(true);
                try {
                    var finder = openFinder(owner);
                    firstShowing(finder, JComboBox.class).setSelectedIndex(1);
                    assertThat(firstShowing(finder, JList.class).getModel().getSize()).isEqualTo(1);
                    withDialogs(List.of(new Step("Save View", prompt -> {
                        firstShowing(prompt, JTextField.class).setText("Reviewed connections");
                        button(prompt, "OK").doClick(0);
                    })), () -> menu(finder, "Save Current Filters as View…"));
                } finally {
                    close(owner);
                }
            });

            var disk = store.load().configurationTree().organization();
            assertThat(disk.views().views()).singleElement().satisfies(view -> {
                assertThat(view.label()).isEqualTo("Reviewed connections");
                assertThat(view.query().includedTags()).containsExactly("reviewed");
            });
            assertThat(disk.views().missingFavorites(Set.of(new ProfileIdentity("internal", "deploy")))).containsExactly(missing);

            var restarted = Guice.createInjector(new AudattyModule(home.resolve(".audatty")));
            SwingTestSupport.runOnEdtAndWait(() -> {
                var owner = restarted.getInstance(MainWindowFactory.class).create();
                owner.setVisible(true);
                try {
                    var finder = openFinder(owner);
                    assertThat(firstShowing(finder, JList.class).getModel().getSize()).isEqualTo(2);
                    withDialogs(List.of(new Step("Open Saved View", prompt -> button(prompt, "OK").doClick(0))),
                            () -> menu(finder, "Open Saved View…"));
                    var results = firstShowing(finder, JList.class);
                    assertThat(results.getModel().getSize()).isEqualTo(1);
                    assertThat(results.getSelectedValue()).isInstanceOfSatisfying(ConnectionInventory.Result.class,
                            result -> assertThat(result.identity()).isEqualTo(new ProfileIdentity("internal", "deploy")));
                    button(finder, "Clear View").doClick(0);
                    assertThat(results.getModel().getSize()).isEqualTo(2);

                    withDialogs(List.of(new Step("Connection Filters", prompt -> {
                        var tabs = named(prompt, "inventoryFilterTabs", JTabbedPane.class);
                        tabs.setSelectedIndex(tabs.indexOfTab("Facets"));
                        named(prompt, "inventoryFacetValue", JTextField.class).setText("role::database");
                        button(prompt, "Add Condition").doClick(0);
                        var conditions = named(prompt, "inventoryFacetConditions", JList.class);
                        assertThat(conditions.getModel().getSize()).isEqualTo(1);
                        assertThat(conditions.getModel().getElementAt(0))
                                .isEqualTo(cz.auderis.audatty.settings.InventoryFacet.parseShorthand("role::database"));
                        button(prompt, "Apply Filters").doClick(0);
                    })), () -> menu(finder, "Edit Filters…"));
                    assertThat(results.getModel().getSize()).isZero();
                    button(finder, "Clear View").doClick(0);

                    withDialogs(List.of(new Step("Review Dependencies", prompt -> button(prompt, "Cancel").doClick(0))), () ->
                            assertThat(TagRelationshipsDialog.repairRemoval(finder, disk, disk.views(),
                                    TagReference.Kind.TAG, "reviewed")).isNull());
                    withDialogs(List.of(
                            new Step("Review Dependencies", prompt -> {
                                var repairs = firstShowing(prompt, JComboBox.class);
                                assertThat(repairs.getItemAt(1).toString()).isEqualTo("Remove this clause");
                                repairs.setSelectedIndex(1);
                                button(prompt, "Continue").doClick(0);
                            }),
                            new Step("Review Deletion", prompt -> button(prompt, "Delete").doClick(0))
                    ), () -> {
                        var repaired = TagRelationshipsDialog.repairRemoval(finder, disk, disk.views(),
                                TagReference.Kind.TAG, "reviewed");
                        assertThat(repaired.views()).singleElement().satisfies(view ->
                                assertThat(view.query().includedTags()).isEmpty());
                        assertThat(repaired.favorites()).containsExactly(missing);
                    });
                } finally {
                    close(owner);
                }
            });
        } finally {
            System.setProperty("user.home", previousHome);
        }
    }

    private void prepareProfiles() throws Exception {
        Files.createDirectories(home.resolve(".audatty"));
        Files.createDirectories(home.resolve(".ssh"));
        Files.writeString(home.resolve(".audatty/settings.json"), """
                {
                  "applicationName": "Audatty saved views fixture",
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

    private static JDialog openFinder(JFrame owner) {
        GuiWorkspaceFixture.menuItem(owner, "Find Saved Connections…").doClick(0);
        return showingDialog("Find Saved Connections");
    }

    private static void menu(JDialog finder, String text) {
        button(finder, "Filters & Views…").doClick(0);
        var popup = Arrays.stream(MenuSelectionManager.defaultManager().getSelectedPath())
                .filter(JPopupMenu.class::isInstance).map(JPopupMenu.class::cast).findFirst().orElseThrow();
        var item = components(popup).filter(JMenuItem.class::isInstance).map(JMenuItem.class::cast)
                .filter(menu -> menu.getText().equals(text)).findFirst().orElseThrow();
        MenuSelectionManager.defaultManager().clearSelectedPath();
        item.doClick(0);
    }

    private record Step(String title, Consumer<JDialog> interaction) { }

    private static void withDialogs(List<Step> steps, Runnable open) {
        var failure = new AtomicReference<Throwable>();
        var remaining = new java.util.ArrayDeque<>(steps);
        var driver = new Timer(25, null);
        driver.addActionListener(event -> {
            var next = remaining.peek();
            if (next == null) {
                return;
            }
            var dialog = showingDialog(next.title());
            if (dialog != null) {
                remaining.remove();
                try {
                    next.interaction().accept(dialog);
                } catch (Throwable error) {
                    failure.set(error);
                    dialog.dispose();
                }
            }
        });
        var timeout = new Timer(3_500, event -> {
            var waiting = remaining.peek();
            failure.compareAndSet(null, new AssertionError("Modal flow timed out at " + (waiting == null ? "completion" : waiting.title())));
            Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                    .filter(JDialog::isModal).forEach(Window::dispose);
        });
        timeout.setRepeats(false);
        driver.start();
        timeout.start();
        try {
            open.run();
        } finally {
            driver.stop();
            timeout.stop();
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        assertThat(remaining).isEmpty();
    }

    private static JDialog showingDialog(String title) {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && dialog.getTitle().equals(title)).findFirst().orElse(null);
    }

    private static JButton button(Component root, String text) {
        return components(root).filter(Component::isShowing).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> button.getText().equals(text)).findFirst().orElseThrow();
    }

    private static <T extends Component> T firstShowing(Component root, Class<T> type) {
        return components(root).filter(Component::isShowing).filter(type::isInstance).map(type::cast)
                .findFirst().orElseThrow();
    }

    private static <T extends Component> T named(Component root, String name, Class<T> type) {
        return components(root).filter(component -> name.equals(component.getName())).filter(type::isInstance)
                .map(type::cast).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Component root) {
        return root instanceof Container container
                ? Stream.concat(Stream.of(root), Arrays.stream(container.getComponents()).flatMap(InventoryViewsAcceptanceTest::components))
                : Stream.of(root);
    }

    private static void close(JFrame owner) {
        Arrays.stream(owner.getOwnedWindows()).forEach(Window::dispose);
        owner.dispose();
    }
}
