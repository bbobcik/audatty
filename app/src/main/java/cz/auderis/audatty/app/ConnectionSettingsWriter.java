package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.UiLayoutSettings;
import org.slf4j.Logger;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

/** Owns the connection settings transaction and its shutdown and recovery guards. */
final class ConnectionSettingsWriter {
    interface Desktop {
        ApplicationSettings settings();
        void settings(ApplicationSettings settings);
        boolean acceptsSessions();
        UiLayoutSettings layout(JFrame frame);
        SensitiveTextVault vault();
        List<DefaultMutableTreeNode> localServers();
        void publishAuthority();
        void refreshTreePresentation(OrganizationSettings previous);
        boolean recover(Component owner, ApplicationSettings committed, List<DefaultMutableTreeNode> servers);
        void refreshSequenceTarget();
        void problem(Component owner, String operation, String reason, String recovery);
    }

    private final ApplicationSettingsStore store;
    private final Desktop desktop;
    private final Logger log;
    private CompletableFuture<Void> pending;
    private boolean recoveryFailed;

    ConnectionSettingsWriter(ApplicationSettingsStore store, Desktop desktop, Logger log) {
        this.store = store;
        this.desktop = desktop;
        this.log = log;
    }

    CompletableFuture<Void> pending() { return pending; }
    boolean recoveryFailed() { return recoveryFailed; }
    void recoverySucceeded() { recoveryFailed = false; }

    boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish) {
        if (desktop.settings() != base || !desktop.acceptsSessions()) {
            desktop.problem(owner, "Save configuration", "EDIT_STALE",
                    "The configuration changed during review. Reopen the edit and review the current settings.");
            return false;
        }
        if (!writable(owner)) return false;
        var retiredValues = base.configurationTree().retiredSequenceValues(tree);
        if (!retiredValues.isEmpty() && desktop.vault().exists()) {
            if (!VaultAccessDialog.unlock(owner, desktop.vault())) return false;
            if (desktop.settings() != base || !desktop.acceptsSessions() || !writable(owner)) {
                desktop.problem(owner, "Save configuration", "EDIT_STALE",
                        "The configuration changed during vault unlock. Review the current settings and try again.");
                return false;
            }
        }
        var completion = new CompletableFuture<Void>();
        pending = completion;
        try {
            var candidate = base.withConfigurationTree(tree).withUiLayoutSettings(desktop.layout(frame));
            var localServers = desktop.localServers();
            var edit = new ConfigurationEdit(base, candidate);
            if (!runWithProgress(owner, "Save Configuration", "Saving connection settings…",
                    () -> edit.commit(base, store::save, () -> {}))) return false;
            desktop.settings(candidate);
            try {
                publish.run();
                desktop.publishAuthority();
                desktop.refreshTreePresentation(base.configurationTree().organization());
            } catch (RuntimeException publicationFailure) {
                log.warn("Connection settings publication failed type={}", publicationFailure.getClass().getSimpleName());
                recoveryFailed = true;
                recoveryFailed = !desktop.recover(owner, candidate, localServers);
            }
            desktop.refreshSequenceTarget();
            forgetRetiredSequenceValues(owner, retiredValues);
            log.info("Connection organization saved");
            return !recoveryFailed;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            recoveryFailed = true;
            desktop.problem(owner, "Save configuration", "EDIT_INTERRUPTED",
                    "The save result could not be checked. Restart Audatty to reopen the saved configuration.");
            return false;
        } catch (ExecutionException failure) {
            desktop.problem(owner, "Save configuration", "EDIT_WRITE_FAILED",
                    "The edit could not be saved. Check the Audatty profile directory and free disk space, then retry.");
            return false;
        } finally {
            pending = null;
            completion.complete(null);
        }
    }

    private void forgetRetiredSequenceValues(Component owner, Set<String> retiredValues) {
        for (String id : retiredValues) {
            try {
                SequenceVaultUpdates.forgetUnused(desktop.vault(), id, this::references);
            } catch (IOException failure) {
                desktop.problem(owner, "Clean up input sequences", "UNUSED_VAULT_VALUE",
                        "Configuration was saved but an unused value could not be removed. Check the vault file and permissions.");
                return;
            }
        }
    }

    boolean references(String id) {
        if (recoveryFailed || desktop.settings().configurationTree().referencesSequenceValue(id)) return true;
        try {
            return store.load().configurationTree().referencesSequenceValue(id);
        } catch (IOException unreadable) {
            log.info("Unused vault value retained because persisted input sequence references could not be checked");
            return true;
        }
    }

    boolean writable(Component owner) {
        try {
            requireWritable();
        } catch (IOException failure) {
            ResizableOptionPane.showMessageDialog(owner, HelpSurfaces.problem(owner, failure.getMessage(), "CONFIGURATION_RELOAD_REQUIRED"),
                    "Save settings", JOptionPane.WARNING_MESSAGE);
            return false;
        }
        return true;
    }

    private void requireWritable() throws IOException {
        if (store.storedSettingsKept()) {
            throw new IOException(OperationDiagnostics.report(log, "Save settings", "SETTINGS_READ_FAILED", DesktopSettings.READ_RECOVERY));
        }
        if (recoveryFailed) {
            throw new IOException(OperationDiagnostics.report(log, "Save settings", "CONFIGURATION_RELOAD_REQUIRED",
                    "Restart Audatty to reload the saved connection configuration before making more changes."));
        }
        if (pending != null) {
            throw new IOException(OperationDiagnostics.report(log, "Save settings", "CONFIGURATION_WRITE_PENDING",
                    "Wait for the current settings save to finish, then try again."));
        }
    }

    static <T> T runWithProgress(Component owner, String title, String message, java.util.concurrent.Callable<T> operation)
            throws InterruptedException, ExecutionException {
        var pane = new JOptionPane(message, JOptionPane.INFORMATION_MESSAGE,
                JOptionPane.DEFAULT_OPTION, null, new Object[0]);
        var progress = ResizableOptionPane.createDialog(pane, owner, title);
        progress.setDefaultCloseOperation(javax.swing.JDialog.DO_NOTHING_ON_CLOSE);
        var worker = new javax.swing.SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return operation.call(); }
            @Override protected void done() { progress.dispose(); }
        };
        worker.execute();
        progress.setVisible(true);
        return worker.get();
    }
}
