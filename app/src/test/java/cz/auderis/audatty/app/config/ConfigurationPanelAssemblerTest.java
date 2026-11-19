package cz.auderis.audatty.app.config;

import cz.auderis.audatty.settings.ConfigurationEditCapability;
import cz.auderis.audatty.settings.ConfigurationScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JLabel;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Verifies modular configuration tab assembly rules.
 */
class ConfigurationPanelAssemblerTest {

    @Test
    void sequenceDraftVetoKeepsTheCurrentEditor() {
        var target = new ConfigurationTarget(ConfigurationScope.INTERNAL_SERVER, "", "", "", Set.of());
        ConfigurationTabModel model = (id, context) -> new JLabel(id);
        var context = new ConfigurationEditorContext(null, target, model);
        var view = new JLabel("sequence draft");
        var editor = new ConfigurationPanelAssembler().assembleEditor(context, List.of(
                new SimpleConfigurationTabContribution("01-sequence", "Sequences", 1,
                        List.of(new SettingsGroupDescriptor("sequence", "Sequences", Set.of(ConfigurationScope.INTERNAL_SERVER), null)),
                        ignored -> view)));
        editor.setSequenceEditor(new ConfigurationEditorPanel.SequenceEditor() {
            public javax.swing.JComponent view() { return view; }
            public boolean hasDraft() { return true; }
            public void discardDraft() { }
            public boolean canLeave() { return false; }
        });

        assertThat(editor.isDirty()).isTrue();
        assertThat(editor.canLeave()).isFalse();
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            INTERNAL_GROUP, GROUP_SETTINGS
            INTERNAL_SERVER, SERVER_CONNECTION_FIELDS
            VIRTUAL_SERVER, AUDATTY_OVERLAY_SETTINGS
            """)
    void shouldExposeTargetEditCapabilities(ConfigurationScope scope, ConfigurationEditCapability capability) {
        // Given
        ConfigurationTarget target = new ConfigurationTarget(scope, "source", "node", "Node", Set.of(capability));

        // When / Then
        assertThat(target.canEdit(capability)).isTrue();
        assertThat(target.canEdit(ConfigurationEditCapability.APPLICATION_SETTINGS)).isFalse();
    }

    @Test
    void shouldAssembleApplicableTabsInStableOrder() {
        // Given
        ConfigurationTarget target = new ConfigurationTarget(
                ConfigurationScope.INTERNAL_SERVER,
                "internal",
                "server",
                "Server",
                Set.of(ConfigurationEditCapability.SERVER_CONNECTION_FIELDS));
        ConfigurationPanelAssembler assembler = new ConfigurationPanelAssembler();

        // When
        var tabs = assembler.assemble(new ConfigurationEditorContext(null, target), List.of(
                tab("02-network", "Network", ConfigurationScope.INTERNAL_SERVER),
                tab("01-main", "Main", ConfigurationScope.INTERNAL_SERVER),
                tab("03-app", "Application", ConfigurationScope.APPLICATION)));

        // Then
        assertThat(tabs.getTabCount()).isEqualTo(2);
        assertThat(tabs.getTitleAt(0)).isEqualTo("Main");
        assertThat(tabs.getTitleAt(1)).isEqualTo("Network");
    }

    private ConfigurationTabContribution tab(String id, String title, ConfigurationScope scope) {
        SettingsGroupDescriptor group = new SettingsGroupDescriptor(id + "-settings", title, Set.of(scope), null);
        return new SimpleConfigurationTabContribution(id, title, Integer.parseInt(id.substring(0, 2)), List.of(group), context -> new JLabel(title));
    }

    @Test
    void shouldRejectTabWithMixedSettingsGroupScopes() {
        // Given
        ConfigurationPanelAssembler assembler = new ConfigurationPanelAssembler();
        SettingsGroupDescriptor server = new SettingsGroupDescriptor(
                "server",
                "Server",
                Set.of(ConfigurationScope.INTERNAL_SERVER),
                null);
        SettingsGroupDescriptor application = new SettingsGroupDescriptor(
                "application",
                "Application",
                Set.of(ConfigurationScope.APPLICATION),
                null);
        ConfigurationTabContribution contribution = new SimpleConfigurationTabContribution(
                "mixed",
                "Mixed",
                10,
                List.of(server, application),
                context -> new JLabel("mixed"));
        ConfigurationTarget target = new ConfigurationTarget(ConfigurationScope.INTERNAL_SERVER, "", "", "", Set.of());

        // When / Then
        assertThatThrownBy(() -> assembler.assemble(new ConfigurationEditorContext(null, target), List.of(contribution)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mixes settings group scopes");
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            INTERNAL_GROUP, 8, General|Authentication|Appearance|Terminal|Shell Timeout|Notifications|Input Sequences|Snippet Variables
            VIRTUAL_GROUP, 1, Overview
            INTERNAL_SERVER, 11, Connection|Authentication|SSH|Appearance|Terminal|Shell Timeout|Notifications|Input Sequences|Snippet Variables|AI Access|Effective settings
            VIRTUAL_SERVER, 8, Connection|Appearance|Terminal|Shell Timeout|Notifications|Input Sequences|Snippet Variables|Effective settings
            """)
    void shouldAssembleStandardInjectedTabsByTargetScope(ConfigurationScope scope, int count, String expectedTitles) {
        // Given
        ConfigurationTarget target = new ConfigurationTarget(scope, "source", "node", "Node", Set.of());
        ConfigurationPanelAssembler assembler = new ConfigurationPanelAssembler(AppConfigurationTabModule.standardContributions());
        ConfigurationTabModel model = (tabId, context) -> new JLabel(tabId);

        // When
        var tabs = assembler.assemble(new ConfigurationEditorContext(null, target, model));

        // Then
        assertThat(tabs.getTabCount()).isEqualTo(count);
        assertThat(tabTitles(tabs)).containsExactly(expectedTitles.split("\\|"));
    }

    private String[] tabTitles(javax.swing.JTabbedPane tabs) {
        String[] titles = new String[tabs.getTabCount()];
        for (int i = 0; i < tabs.getTabCount(); i++) {
            titles[i] = tabs.getTitleAt(i);
        }
        return titles;
    }
}
