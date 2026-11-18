package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DisplayAppearanceOverlayTest {
    @Test
    void rebuildingOverlayKeepsInputSequencesAndDisplaySnapshots() {
        var sequence = ScopedInputSequences.Entry.normal("id", "Review", "fixture");
        var row = new DisplayAppearanceProfile(new DisplayAppearanceProfile.DisplayId("external"), "External",
                DisplayAppearanceSnapshot.capture(TerminalPreferences.defaults(), false));
        var overlay = VirtualServerOverlay.empty("ssh-config", "gateway").withSequenceEntries(List.of(sequence))
                .withDisplayAppearances(List.of(row));
        var tree = ConfigurationTree.defaults().withVirtualServerOverlays(List.of(overlay));
        var profile = new SavedServerProfile("imported-gateway", "Gateway", "example.test", 22, "operator",
                SavedServerAuthentication.PASSWORD, "", "", InheritableTerminalPreferences.empty());
        var host = new SshConfigHost("gateway", "example.test", "operator", 22, "", List.of());
        var server = new ServerNode(profile, false, "ssh-config", host, List.of());
        var updated = ConnectionTreeSnapshot.withImportedProfileOverlay(tree, server, profile).overlay("ssh-config", "gateway").orElseThrow();
        assertThat(updated.sequenceEntries()).containsExactly(sequence);
        assertThat(updated.displayAppearances()).containsExactly(row);
        var rebuilt = ConnectionTreeSnapshot.virtualServerOverlays(ApplicationSettings.defaults().withConfigurationTree(tree),
                List.of(server));
        assertThat(rebuilt).singleElement().satisfies(value -> {
            assertThat(value.sequenceEntries()).containsExactly(sequence);
            assertThat(value.displayAppearances()).containsExactly(row);
        });
    }
}
