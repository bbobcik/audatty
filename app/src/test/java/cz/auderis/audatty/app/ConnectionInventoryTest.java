package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ApplicationNode;
import cz.auderis.audatty.app.gui.connection.ConnectionInventory;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.tree.DefaultMutableTreeNode;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectionInventoryTest {

    @ParameterizedTest
    @CsvSource({"deploy, deploy", "intgr dply, imported", "platform ssh-cfg, imported", "ops@lab, imported"})
    void ranksLiteralMatchesAndFindsFuzzyTermsAcrossFields(String query, String expectedId) {
        var root = fixture();
        assertThat(ConnectionInventory.capture(root).search(query).getFirst().key().nodeId()).isEqualTo(expectedId);
    }

    @Test
    void keepsSameNamedProfilesSeparateAndRechecksTheExactResult() {
        var root = fixture();
        var local = server("internal", "shared", "Duplicate", "local.example");
        var imported = server("ssh-config", "shared", "Duplicate", "remote.example");
        root.add(local);
        root.add(imported);

        var matches = ConnectionInventory.capture(root).search("duplicate");
        assertThat(matches).hasSize(2);
        assertThat(matches.get(0).provenance()).contains("Audatty");
        assertThat(matches.get(1).provenance()).contains("OpenSSH");
        assertThat(ConnectionInventory.resolve(root, matches.get(1))).contains(imported);

        root.remove(imported);
        assertThat(ConnectionInventory.resolve(root, matches.get(1))).isEmpty();
        assertThat(ConnectionInventory.resolve(root, matches.get(0))).contains(local);
    }

    @ParameterizedTest
    @CsvSource({"local.example", "other.example"})
    void rejectsAKeyThatBecomesAmbiguousEvenIfOnlyOneRowMatches(String otherHost) {
        var root = fixture();
        root.add(server("internal", "shared", "First", "local.example"));
        var original = ConnectionInventory.capture(root).search("first").getFirst();
        root.add(server("internal", "shared", "Second", otherHost));

        var result = ConnectionInventory.capture(root).search("first").getFirst();
        assertThat(result.ambiguous()).isTrue();
        assertThat(ConnectionInventory.resolve(root, original)).isEmpty();
        assertThat(ConnectionInventory.resolve(root, result)).isEmpty();
    }

    @Test
    void excludesTemporaryConnectionsAndSearchesBeyondTheInitialPage() {
        var root = fixture();
        root.add(new DefaultMutableTreeNode(new ServerNode(profile("temporary", "Temporary", "temporary.example"), false)));
        for (int index = 0; index < 2_000; index++) {
            root.add(server("internal", "batch-" + index, "Batch " + index, "batch.example"));
        }
        root.add(server("internal", "zone", "Zonal Relay", "zone.example"));

        var inventory = ConnectionInventory.capture(root);
        assertThat(inventory.search("temporary")).isEmpty();
        assertThat(inventory.search("znl rly")).extracting(result -> result.key().nodeId()).containsExactly("zone");
    }

    static DefaultMutableTreeNode fixture() {
        var root = new DefaultMutableTreeNode(new ApplicationNode("Inventory fixture"));
        root.add(server("internal", "deploy", "Deploy", "dev.example"));
        var platform = new DefaultMutableTreeNode(new GroupNode("group", "Platform", null, null));
        platform.add(server("ssh-config", "imported", "Integration Deploy", "lab.example"));
        root.add(platform);
        return root;
    }

    static DefaultMutableTreeNode server(String source, String id, String name, String host) {
        return new DefaultMutableTreeNode(new ServerNode(profile(id, name, host), source.equals("internal"), source));
    }

    private static SavedServerProfile profile(String id, String name, String host) {
        return new SavedServerProfile(id, name, host, 22, "ops", SavedServerAuthentication.PASSWORD,
                "", "", InheritableTerminalPreferences.empty());
    }
}
