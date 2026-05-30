package cz.auderis.audatty.app;

import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies application preferences tab assembly.
 */
class PreferencesDialogTest {

    @Test
    void shouldAssembleApplicationTabsThroughConfigurationAssembler() {
        // Given
        PreferencesDialog dialog = new PreferencesDialog(new ConfigurationPanelAssembler());

        // When
        var tabs = dialog.contentPanel();

        // Then
        assertThat(tabs.getTabCount()).isEqualTo(5);
        assertThat(tabTitles(tabs)).containsExactly(
                "Application",
                "Visual",
                "Shell integration",
                "Presentation",
                "AI integration");
    }

    private String[] tabTitles(javax.swing.JTabbedPane tabs) {
        String[] titles = new String[tabs.getTabCount()];
        for (int i = 0; i < tabs.getTabCount(); i++) {
            titles[i] = tabs.getTitleAt(i);
        }
        return titles;
    }
}
