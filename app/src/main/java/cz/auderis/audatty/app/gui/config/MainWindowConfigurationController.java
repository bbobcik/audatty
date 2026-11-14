package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalVisualPreferences;

import javax.swing.JFrame;
import java.io.IOException;

/**
 * Supplies main-window behavior needed by modular configuration tab components.
 */
public interface MainWindowConfigurationController {

    /**
     * Persists the current settings tree and implicit layout state.
     */
    void saveSettings(JFrame frame);

    /**
     * Refreshes the currently selected workspace content after a structural edit.
     */
    void refreshCurrentWorkspace(JFrame frame);

    /**
     * Notifies the connection manager that the selected tree node label changed.
     */
    void selectedNodeChanged();

    /**
     * Returns inherited terminal defaults that apply before this group.
     */
    TerminalPreferences ancestorTerminalPreferences(GroupConfigurationModel group);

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

    void saveTerminalVisual(JFrame frame, GroupConfigurationModel group, TerminalVisualPreferences visual) throws IOException;

    void saveTerminalVisual(JFrame frame, ServerConfigurationModel server, TerminalVisualPreferences visual) throws IOException;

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
