package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies source-aware configuration tree behavior.
 */
class ConfigurationTreeTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            root, Connections
            custom-root, Custom
            """)
    void shouldCreateInternalSourceFromLegacyRoot(String id, String name) {
        // Given
        ConnectionGroup legacyRoot = new ConnectionGroup(
                id,
                name,
                InheritableTerminalPreferences.empty(),
                InheritableAuthenticationSettings.empty(),
                List.of(),
                List.of());

        // When
        ConfigurationTree tree = ConfigurationTree.fromLegacyRoot(legacyRoot);

        // Then
        assertThat(tree.sources())
                .singleElement()
                .satisfies(source -> {
                    assertThat(source.type()).isEqualTo(ConfigurationSourceType.INTERNAL);
                    assertThat(source.rootGroup()
                                     .id()).isEqualTo(id);
                    assertThat(source.rootGroup()
                                     .sourceType()).isEqualTo(ConfigurationSourceType.INTERNAL);
                });
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            ssh-config, prod
            imported, staging
            """)
    void shouldFindVirtualServerOverlayBySourceAndServerKey(String sourceId, String serverKey) {
        // Given
        VirtualServerOverlay overlay = VirtualServerOverlay.empty(sourceId, serverKey);
        ConfigurationTree tree = new ConfigurationTree(
                ConfigurationTree.CURRENT_VERSION,
                List.of(ConfigurationSourceSettings.internalRoot(ConnectionGroup.root())),
                List.of(overlay));

        // When / Then
        assertThat(tree.overlay(sourceId, serverKey)).contains(overlay);
        assertThat(tree.overlay(sourceId, "missing")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            prod, Incident
            staging, Maintenance
            """)
    void shouldReplaceVirtualServerOverlays(String serverKey, String title) {
        // Given
        ConfigurationTree tree = ConfigurationTree.defaults();
        VirtualServerOverlay overlay = new VirtualServerOverlay(
                "ssh-config",
                serverKey,
                title,
                InheritableTerminalPreferences.empty(),
                false,
                McpAccessPreset.OFF,
                AntiIdleSettings.disabled(),
                SshKeepaliveSettings.disabled(),
                List.of());

        // When
        ConfigurationTree updated = tree.withVirtualServerOverlays(List.of(overlay));

        // Then
        assertThat(updated.overlay("ssh-config", serverKey))
                .get()
                .extracting(VirtualServerOverlay::presentationTitle)
                .isEqualTo(title);
    }
}
