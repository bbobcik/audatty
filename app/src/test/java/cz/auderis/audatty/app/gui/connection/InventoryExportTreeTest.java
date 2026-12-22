package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JTree;
import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class InventoryExportTreeTest {
    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void widensAGroupRowThatGainsATickCount(int tickedRow) {
        SwingTestSupport.runOnEdtAndWait(() -> {
            var profiles = List.of(profile("first"), profile("second"));
            var tree = new JTree(ProfileChecklist.tree(new ConnectionGroup("root", "Connections",
                    InheritableTerminalPreferences.empty(), List.of(), profiles)));
            InventoryExportDialog.configure(tree, new HashSet<>(), () -> { });
            int before = tree.getRowBounds(0).width;

            tree.setSelectionRow(tickedRow);
            tree.getActionMap().get("tick").actionPerformed(null);

            assertThat(tree.getRowBounds(0).width).isGreaterThan(before);
        });
    }

    private static SavedServerProfile profile(String id) {
        return new SavedServerProfile(id, id, "example.test", 22, "", SavedServerAuthentication.PASSWORD, "", "",
                InheritableTerminalPreferences.empty());
    }
}
