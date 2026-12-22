package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.ssh.SftpTransferService;
import cz.auderis.audatty.ssh.SshConnectionParameters;

import javax.swing.*;
import java.awt.Component;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Modeless window host for the SFTP workspace. */
public final class SftpTransferDialog {
    private final SftpTransferService transferService;
    private final Consumer<SftpTransferActivity> activities;
    private final SftpPaneAppearance defaultAppearance;
    private Consumer<JDialog> placement = ignored -> {};
    private Runnable onClosed = () -> {};
    private SftpWorkspace workspace;
    private JDialog window;
    private SftpNavigation.Catalog catalog = SftpNavigation.Catalog.transientCatalog();
    private Consumer<String> completion = ignored -> {};
    private cz.auderis.audatty.settings.SftpNavigationPreferences.EndpointKey endpointKey;

    public SftpTransferDialog(SftpTransferService transferService, Consumer<SftpTransferActivity> activities,
                              SftpPaneAppearance defaultAppearance) {
        this.transferService = transferService;
        this.activities = activities;
        this.defaultAppearance = defaultAppearance;
    }

    public static boolean confirmDirectory(Component owner, String session, SessionCurrentDirectory directory) {
        return SftpBrowser.confirmDirectory(owner, session, directory);
    }

    public void placeWith(Consumer<JDialog> place) { placement = place; }
    void noticeWith(Consumer<String> sink) { completion = sink; }

    void navigateWith(SftpNavigation.Catalog catalog, cz.auderis.audatty.settings.SftpNavigationPreferences.EndpointKey key) {
        this.catalog = catalog;
        endpointKey = key;
    }

    public void showProfile(JFrame owner, SshConnectionParameters parameters, String profile, SftpPaneAppearance appearance) {
        show(SftpWorkspace.Opening.profile(owner, parameters, profile, appearance, defaultAppearance, activities));
    }

    public void show(Window owner, SshConnectionParameters parameters, Optional<SessionCurrentDirectory> initial,
                     Supplier<Optional<SessionCurrentDirectory>> directory, SftpSessionTarget source,
                     Supplier<List<SftpSessionTarget>> availableSessions) {
        show(SftpWorkspace.Opening.session(owner, parameters, initial, directory, source, availableSessions,
                defaultAppearance, activities));
    }

    private void show(SftpWorkspace.Opening opening) {
        var owned = new SftpWorkspace(opening, transferService);
        owned.configureNavigation(catalog, endpointKey);
        owned.noticeWith(completion, () -> {});
        owned.onClosing(this::detach);
        owned.onClosed(() -> onClosed.run());
        attach(owned);
        owned.start();
    }

    void attach(SftpWorkspace workspace) {
        attach(workspace.owner(), workspace, true);
    }

    void attach(Window owner, SftpWorkspace workspace, boolean requestFocus) {
        this.workspace = workspace;
        var dialog = new JDialog(owner, "SFTP Transfer");
        window = dialog;
        dialog.setAutoRequestFocus(requestFocus);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.setContentPane(workspace.component());
        HelpSurfaces.attach(dialog, "session.sftp");
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { workspace.requestClose(); }
            @Override public void windowClosed(WindowEvent event) {
                if (window == dialog) workspace.closeAsync();
            }
        });
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        placement.accept(dialog);
        dialog.setVisible(true);
        if (requestFocus) workspace.focusFiles();
    }

    void detach() {
        var dialog = window;
        window = null;
        if (dialog == null) return;
        dialog.setContentPane(new JPanel());
        dialog.dispose();
    }

    void reveal() {
        if (window == null) return;
        window.toFront();
        workspace.focusFiles();
    }

    public void onClosed(Runnable action) { onClosed = action; }
    public boolean hasPendingWork() { return workspace != null && workspace.hasPendingWork(); }
    public CompletionStage<Void> closeAsync() {
        return workspace == null ? CompletableFuture.completedFuture(null) : workspace.closeAsync();
    }

    record TransferRequest(Path localDirectory, String fileName, String remoteFile, boolean overwrite,
                           long localGeneration, long remoteGeneration) {
        Path localFile() { return localDirectory.resolve(fileName); }
    }
}
