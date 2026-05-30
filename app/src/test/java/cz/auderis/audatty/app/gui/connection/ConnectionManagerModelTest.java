package cz.auderis.audatty.app.gui.connection;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies connection manager model behavior independent of the main window.
 */
class ConnectionManagerModelTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            group:internal:root, group:internal:root
            server:internal:prod, server:internal:prod
            session:r001, application
            missing:internal:x, application
            """)
    void shouldRestoreSelectionWithFallback(String requestedKey, String expectedKey) {
        // Given
        Fixture fixture = fixture();

        // When
        TreePath restored = fixture.model.restoreSelection(fixture.tree, requestedKey);

        // Then
        DefaultMutableTreeNode selected = (DefaultMutableTreeNode) restored.getLastPathComponent();
        assertThat(fixture.model.key(selected).externalForm()).isEqualTo(expectedKey);
    }

    @Test
    void shouldExpandAllRowsUntilExpansionIsRemembered() {
        // Given
        Fixture fixture = fixture();

        // When
        fixture.model.restoreExpansion(fixture.tree, false, List.of());

        // Then
        assertThat(fixture.tree.isExpanded(new TreePath(fixture.root.getPath()))).isTrue();
        assertThat(fixture.tree.isExpanded(new TreePath(fixture.group.getPath()))).isTrue();
    }

    @Test
    void shouldRestoreRememberedExpansionOnly() {
        // Given
        Fixture fixture = fixture();

        // When
        fixture.model.restoreExpansion(fixture.tree, true, List.of("application"));

        // Then
        assertThat(fixture.tree.isExpanded(new TreePath(fixture.root.getPath()))).isTrue();
        assertThat(fixture.tree.isExpanded(new TreePath(fixture.group.getPath()))).isFalse();
    }

    @Test
    void shouldNotPersistRuntimeSessionExpansionKeys() {
        // Given
        Fixture fixture = fixture();
        fixture.tree.expandPath(new TreePath(fixture.root.getPath()));
        fixture.tree.expandPath(new TreePath(fixture.group.getPath()));
        fixture.tree.expandPath(new TreePath(fixture.server.getPath()));
        fixture.tree.expandPath(new TreePath(fixture.session.getPath()));

        // When
        List<String> expandedKeys = fixture.model.expandedKeys(fixture.tree);

        // Then
        assertThat(expandedKeys)
                .contains("application", "group:internal:root", "server:internal:prod")
                .doesNotContain("session:r001");
    }

    @Test
    void shouldPublishLogicalSelectionEvents() {
        // Given
        Fixture fixture = fixture();
        List<ConnectionSelection> selections = new ArrayList<>();
        fixture.model.addListener(selections::add);

        // When
        fixture.model.publishSelection(fixture.server);

        // Then
        assertThat(selections)
                .singleElement()
                .satisfies(selection -> {
                    assertThat(selection.key()).isEqualTo(ConnectionNodeKey.server("internal", "prod"));
                    assertThat(selection.displayName()).isEqualTo("Prod");
                });
    }

    private Fixture fixture() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Application");
        DefaultMutableTreeNode group = new DefaultMutableTreeNode("Connections");
        DefaultMutableTreeNode server = new DefaultMutableTreeNode("Prod");
        DefaultMutableTreeNode session = new DefaultMutableTreeNode("Runtime");
        root.add(group);
        group.add(server);
        server.add(session);
        Map<Object, ConnectionNodeKey> keys = Map.of(
                "Application", ConnectionNodeKey.application(),
                "Connections", ConnectionNodeKey.group("internal", "root"),
                "Prod", ConnectionNodeKey.server("internal", "prod"),
                "Runtime", ConnectionNodeKey.session("r001"));
        ConnectionManagerModel model = new ConnectionManagerModel(root, keys::get);
        JTree tree = new JTree(model.treeModel());
        return new Fixture(root, group, server, session, model, tree);
    }

    private record Fixture(
            DefaultMutableTreeNode root,
            DefaultMutableTreeNode group,
            DefaultMutableTreeNode server,
            DefaultMutableTreeNode session,
            ConnectionManagerModel model,
            JTree tree
    ) {
    }
}
