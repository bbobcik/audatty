package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.config.PreferencesDialog;
import cz.auderis.audatty.app.gui.config.DisplayAppearanceDialog;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.FontChoice;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.SftpNavigationPreferences;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.Scope;
import cz.auderis.audatty.settings.UiLayoutSettings;
import org.slf4j.Logger;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import java.awt.Component;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

/** Owns desktop preferences and layout persistence, preserving the live settings baseline. */
final class DesktopSettings {
    static final String READ_RECOVERY = "The saved settings could not be loaded, so Audatty uses default settings and leaves settings.json unchanged. "
            + "Correct the file or restore a copy, then restart Audatty. If it holds old credentials, choose Tools > Credential Migration first.";

    interface Desktop {
        boolean acceptsSessions();
        boolean writable(Component owner);
        UiLayoutSettings currentLayout(JFrame frame);
        UiLayoutSettings persistedLayout(JFrame frame);
        boolean hasActiveProfile();
        ConfigurationTree currentTree(ApplicationSettings settings);
        DisplayAppearanceDialog.ReferenceDisplay referenceDisplay(JFrame frame);
        InputSequenceDesktop inputSequences();
        javax.swing.JComponent snippetVariables(JFrame frame, Runnable saved);
        SensitiveTextVault vault();
        void restoreChrome(UiLayoutSettings.ChromeVisibility visible, UiLayoutSettings.ChromeVisibility beforeCompact);
        void applyAliases(boolean firstOnly);
        void refreshTerminals();
        void publishProfileAuthority();
        void problem(Component owner, String operation, String reason, String recovery);
    }

    private final ApplicationSettingsStore store;
    private final Desktop desktop;
    private final Logger log;
    private volatile ApplicationSettings settings;
    private volatile java.util.concurrent.CompletableFuture<Void> sftpWrites = java.util.concurrent.CompletableFuture.completedFuture(null);

    DesktopSettings(ApplicationSettingsStore store, Desktop desktop, Logger log) {
        this.store = store;
        this.desktop = desktop;
        this.log = log;
    }

    ApplicationSettings settings() { return settings; }
    void settings(ApplicationSettings value) {
        var current = settings;
        if (current == null || current.systemPreferences().sftpNavigation().equals(value.systemPreferences().sftpNavigation())) {
            settings = value;
        } else {
            var system = value.systemPreferences().withSftpNavigation(current.systemPreferences().sftpNavigation());
            settings = value.withSystemPreferences(system);
        }
    }

    boolean updateSftpNavigation(JFrame frame, java.util.function.UnaryOperator<SftpNavigationPreferences> change, boolean persistNow) {
        if (!desktop.acceptsSessions() || persistNow && !desktop.writable(frame)) return false;
        var system = settings.systemPreferences();
        var updated = change.apply(system.sftpNavigation());
        if (system.sftpNavigation().equals(updated)) return true;
        settings = settings.withSystemPreferences(system.withSftpNavigation(updated));
        if (persistNow) sftpWrites = sftpWrites.thenRunAsync(() -> persistSftpNavigation(frame));
        return true;
    }

    private void persistSftpNavigation(JFrame frame) {
        try {
            store.saveSftpNavigation(() -> settings.systemPreferences().sftpNavigation());
        } catch (IOException failure) {
            String recovery = "The bookmark change could not be saved. Check access to the Audatty settings directory.";
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (desktop.acceptsSessions()) desktop.problem(frame, "Save SFTP bookmark", "SFTP_BOOKMARK_SAVE_FAILED", recovery);
                else cz.auderis.audatty.app.diagnostics.OperationDiagnostics.report(log, "Save SFTP bookmark", "SFTP_BOOKMARK_SAVE_FAILED", recovery);
            });
        }
    }

    static boolean preferencesCurrent(ApplicationSettings live, ApplicationSettings baseline) {
        if (live == baseline) return true;
        if (live == null || baseline == null) return false;
        var oldNavigation = baseline.systemPreferences().sftpNavigation();
        return live.withSystemPreferences(live.systemPreferences().withSftpNavigation(oldNavigation)).equals(baseline);
    }

    void showPreferences(JFrame frame) {
        log.info("Application settings requested");
        try {
            var baseline = new AtomicReference<>(settings);
            var current = store.load().withUiLayoutSettings(desktop.currentLayout(frame));
            var location = InputSequenceDesktop.applicationSequenceLocation();
            var catalog = new InputSequenceCatalogEditor(location.label(),
                    desktop.inputSequences().sequenceAccess(frame, location, () -> preferencesCurrent(settings, baseline.get()),
                            () -> baseline.set(settings)), desktop.vault());
            catalog.setFixedWidthFont(FixedWidthFonts.resolve(FontChoice.terminal(current.terminalPreferences())).font());
            new PreferencesDialog().show(frame, current, catalog, desktop.referenceDisplay(frame),
                            desktop.snippetVariables(frame, () -> baseline.set(settings)))
                    .ifPresent(updated -> savePreferences(frame, baseline.get(), current.uiLayoutSettings(), updated));
        } catch (IOException failure) {
            desktop.problem(frame, "Open settings", "SETTINGS_READ_FAILED",
                    "Application settings could not be read. Check the Audatty profile directory and try again.");
        }
    }

    void savePreferences(JFrame frame, ApplicationSettings baseline, UiLayoutSettings openedLayout, ApplicationSettings updated) {
        if (!desktop.acceptsSessions() || !desktop.writable(frame)) return;
        if (!preferencesCurrent(settings, baseline)) {
            desktop.problem(frame, "Save settings", "EDIT_STALE",
                    "The configuration changed while Settings was open. Reopen Settings and try again.");
            return;
        }
        var preferences = updated.uiLayoutSettings();
        var live = desktop.currentLayout(frame);
        var opened = normalChrome(openedLayout);
        var requested = normalChrome(preferences);
        var current = normalChrome(live);
        var normal = new UiLayoutSettings.ChromeVisibility(
                requested.manager() == opened.manager() ? current.manager() : requested.manager(),
                requested.detailedStatus() == opened.detailedStatus() ? current.detailedStatus() : requested.detailedStatus(),
                current.sessionToolbar());
        boolean compact = live.chromeBeforeCompact() != null;
        var liveLayout = live.withWorkspacePreferences(preferences.rememberConnectionTreeExpansion(),
                preferences.showFirstOpenSshAliasOnly(), compact ? live.chromeVisibility() : normal, compact ? normal : null);
        var stored = desktop.persistedLayout(frame);
        var layout = !desktop.hasActiveProfile() ? liveLayout : stored.withWorkspacePreferences(
                preferences.rememberConnectionTreeExpansion(), preferences.showFirstOpenSshAliasOnly(),
                stored.chromeVisibility(), stored.chromeBeforeCompact());
        var scope = Scope.application();
        var tree = desktop.currentTree(settings).withDisplayAppearanceProfiles(scope,
                updated.configurationTree().displayAppearanceProfiles(scope))
                .withDisplayPositionPreferences(updated.configurationTree().displayPositionPreferences());
        var system = updated.systemPreferences().withSftpNavigation(settings.systemPreferences().sftpNavigation());
        var candidate = updated.withConfigurationTree(tree).withUiLayoutSettings(layout).withSystemPreferences(system);
        try {
            store.save(candidate);
        } catch (IOException failure) {
            desktop.problem(frame, "Save settings", "SETTINGS_WRITE_FAILED",
                    "Application settings could not be saved. Check that the Audatty profile directory is writable, then retry.");
            return;
        }
        boolean aliasesChanged = baseline.uiLayoutSettings().showFirstOpenSshAliasOnly() != layout.showFirstOpenSshAliasOnly();
        settings = candidate;
        desktop.restoreChrome(liveLayout.chromeVisibility(), liveLayout.chromeBeforeCompact());
        if (aliasesChanged) desktop.applyAliases(layout.showFirstOpenSshAliasOnly());
        desktop.refreshTerminals();
        log.info("Application settings saved mcpEnabled={} showSpecialKeys={}", candidate.mcpSettings().enabled(),
                candidate.presentationSettings().showSpecialKeys());
    }

    private static UiLayoutSettings.ChromeVisibility normalChrome(UiLayoutSettings layout) {
        return layout.chromeBeforeCompact() == null ? layout.chromeVisibility() : layout.chromeBeforeCompact();
    }

    void saveSettings(JFrame frame) {
        if (!desktop.acceptsSessions() || !desktop.writable(frame)) return;
        desktop.publishProfileAuthority();
        try {
            var settings = this.settings;
            var candidate = new ApplicationSettings(settings.applicationName(), settings.lastHost(), settings.lastPort(),
                    settings.lastUsername(), settings.lastPrivateKeyFile(), settings.scrollbackSize(), settings.terminalPreferences(),
                    desktop.currentTree(settings), settings.mcpSettings(), settings.inputSequences(), settings.presentationSettings(),
                    settings.sensitiveTextEntries()).withUiLayoutSettings(desktop.persistedLayout(frame))
                    .withSystemPreferences(settings.systemPreferences());
            this.settings = candidate;
            store.save(candidate);
            log.info("Connection profile settings saved groupCount={} serverCount={}", candidate.rootGroup().groups().size(),
                    candidate.rootGroup().servers().size());
        } catch (IOException exception) {
            log.warn("Unable to save connection profile settings", exception);
            ResizableOptionPane.showMessageDialog(frame, HelpSurfaces.problem(frame, exception.getMessage(), "SETTINGS_WRITE_FAILED"),
                    "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    void persistMainWindowLayout(ApplicationSettings finalSettings) {
        sftpWrites.join();
        try {
            store.save(finalSettings);
            log.info("Main window layout saved width={} height={} dividerLocation={}",
                    finalSettings.uiLayoutSettings().mainWindowWidth(), finalSettings.uiLayoutSettings().mainWindowHeight(),
                    finalSettings.uiLayoutSettings().connectionManagerDividerLocation());
        } catch (IOException exception) {
            log.warn("Unable to save main window layout", exception);
        }
    }

    ApplicationSettings loadSettings(JFrame frame) {
        try {
            ApplicationSettings loadedSettings = store.load();
            log.info("Application settings loaded into main window");
            return loadedSettings;
        } catch (IOException exception) {
            store.keepStoredSettings();
            String message = OperationDiagnostics.report(log, "Load settings", "SETTINGS_READ_FAILED", READ_RECOVERY);
            ResizableOptionPane.showMessageDialog(frame, HelpSurfaces.problem(frame, message, "SETTINGS_READ_FAILED"),
                    "Settings Error", JOptionPane.ERROR_MESSAGE);
            return ApplicationSettings.defaults();
        }
    }
}
