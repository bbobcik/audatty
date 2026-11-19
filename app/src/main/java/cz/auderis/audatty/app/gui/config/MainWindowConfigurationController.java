package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.config.ConfigurationEditorPanel;

import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.DisplayAppearanceProfile;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.app.config.ConfigurationTarget;

import javax.swing.JFrame;
import java.util.List;
import java.util.function.Function;

/**
 * Supplies main-window behavior needed by modular configuration tab components.
 */
public interface MainWindowConfigurationController {

    boolean commitDraft(JFrame frame, ConfigurationTarget target, ConfigurationDraft baseline, ConfigurationDraft candidate);

    default List<DisplayAppearanceProfile> displayAppearanceProfiles() { return List.of(); }

    default Function<InheritableTerminalPreferences, DisplayAppearanceDialog.Context> displayAppearanceContext(JFrame frame) {
        return null;
    }

    default ConfigurationEditorPanel.SequenceEditor inputSequences(JFrame frame) { return null; }

    default javax.swing.JComponent snippetVariables(JFrame frame) { return null; }

    /**
     * Returns inherited terminal defaults that apply before this group.
     */
    TerminalPreferences ancestorTerminalPreferences(GroupConfigurationModel group);

    default cz.auderis.audatty.settings.SessionAttentionSettings ancestorNotifications(GroupConfigurationModel group) {
        return cz.auderis.audatty.settings.SessionAttentionSettings.DEFAULTS;
    }

    /**
     * Returns inherited terminal defaults that apply before this server.
     */
    TerminalPreferences ancestorTerminalPreferences(ServerConfigurationModel server);

    /**
     * Returns inherited effective connection settings that apply before this server.
     */
    EffectiveConnectionSettings ancestorEffectiveSettings(ServerConfigurationModel server);

    EffectiveConnectionExplanation explainEffectiveSettings(ServerConfigurationModel server);

    boolean canEditTerminalVisual(GroupConfigurationModel group);

    boolean canEditTerminalVisual(ServerConfigurationModel server);

    /**
     * Opens a terminal session for the selected server model.
     */
    void openSession(JFrame frame, ServerConfigurationModel server);

    /**
     * Opens an SFTP transfer dialog for the selected server model.
     */
    void openSftpTransfer(JFrame frame, ServerConfigurationModel server);

    /** Reviews a public key and verifies a fresh selected-key login. */
    default void reviewKeyEnrollment(JFrame frame, ServerConfigurationModel server) { }

    /** Reviews a named bastion path before opening the selected saved server. */
    default void reviewSshRoute(JFrame frame, ServerConfigurationModel server) { }
}
