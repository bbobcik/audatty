package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.workspace.WorkspaceProfileManagerDialog;
import cz.auderis.audatty.app.launch.LaunchIntent;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.workspace.WorkspaceProfiles;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/** Owns the named workspace document and its desktop management flow. */
public final class NamedWorkspaceDesktop {
    public interface Access {
        <T> T progress(JFrame frame, String operation, Callable<T> work) throws InterruptedException, ExecutionException;
        void problem(JFrame frame, String operation, String reason, String recovery);
        boolean acceptsSessions();
        void changed(JFrame frame);
        void open(JFrame frame, WorkspaceProfile profile);
        void renamed(WorkspaceProfile oldProfile, WorkspaceProfile renamed);
        void deleted(WorkspaceProfile profile);
    }

    private final WorkspaceProfiles workspaceProfiles;
    private final Access access;
    private WorkspaceProfiles.Document document = new WorkspaceProfiles.Document(1, List.of(), List.of());

    public NamedWorkspaceDesktop(WorkspaceProfiles workspaceProfiles, Access access) {
        this.workspaceProfiles = workspaceProfiles;
        this.access = access;
    }

    public void loadInitial(JFrame frame) {
        try {
            document = workspaceProfiles.read();
        } catch (IOException ignored) {
            SwingUtilities.invokeLater(() -> access.problem(frame, "Read workspace profiles", "WORKSPACE_READ_FAILED",
                    "Check workspace-profiles-v1.json and the legacy workspace files in the Audatty directory."));
        }
    }

    public WorkspaceProfiles.Document document() { return document; }

    public Optional<WorkspaceProfiles.Document> read(JFrame frame) {
        return workspaceIo(frame, "Read Workspace Profiles", workspaceProfiles::read);
    }

    public void recordOpened(JFrame frame, WorkspaceProfile profile) {
        workspaceIo(frame, "Record Workspace Use", () -> {
            workspaceProfiles.markOpened(profile.id());
            return workspaceProfiles.read();
        }).ifPresent(value -> accept(frame, value));
    }

    private <T> Optional<T> workspaceIo(JFrame frame, String operation, java.util.concurrent.Callable<T> work) {
        try {
            return Optional.of(access.progress(frame, operation, work));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException failure) {
            if (failure.getCause() instanceof WorkspaceProfiles.Conflict) {
                access.problem(frame, operation, "WORKSPACE_CHANGED",
                        "The workspace has changed or the name is already in use. Reopen Workspace Profiles and review the current entry.");
                return Optional.empty();
            }
        }
        access.problem(frame, operation, "WORKSPACE_STORAGE_FAILED",
                "Check workspace-profiles-v1.json and the Audatty directory permissions, then retry.");
        return Optional.empty();
    }

    public void load(JFrame frame, java.util.function.Consumer<WorkspaceProfiles.Document> use) {
        workspaceIo(frame, "Read Workspace Profiles", workspaceProfiles::read).ifPresent(document -> {
            accept(frame, document);
            use.accept(document);
        });
    }

    private void accept(JFrame frame, WorkspaceProfiles.Document document) {
        this.document = document;
        access.changed(frame);
    }

    public void choose(JFrame frame, boolean manage) {
        load(frame, document -> {
            if (document.profiles().isEmpty()) {
                ResizableOptionPane.showMessageDialog(frame, "Save a workspace to make it available here.",
                        "Workspace Profiles", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            var selection = WorkspaceProfileManagerDialog.show(frame, document.profiles(), manage);
            if (selection == null) return;
            var profile = selection.profile();
            switch (selection.command()) {
                case OPEN -> access.open(frame, profile);
                case RENAME -> {
                    String name = ResizableOptionPane.showInputDialog(frame, "Workspace name", "Rename Workspace",
                            JOptionPane.PLAIN_MESSAGE);
                    if (name == null) return;
                    if (!LaunchIntent.Workspace.validName(name.strip())) {
                        access.problem(frame, "Rename workspace", "INVALID_WORKSPACE_NAME",
                                "Enter a name from 1 to 64 characters without control characters.");
                        return;
                    }
                    var renamed = profile.renamed(name.strip());
                    if (write(frame, profile, renamed)) access.renamed(profile, renamed);
                }
                case DELETE -> {
                    var name = new javax.swing.JTextField(profile.name());
                    name.setEditable(false);
                    Object[] options = {"Delete Workspace", "Cancel"};
                    if (ResizableOptionPane.showOptionDialog(frame,
                            new Object[]{name, "Delete this workspace profile and its saved arrangements?"},
                            "Delete Workspace", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                            null, options, options[1]) == 0 && write(frame, profile, null)) {
                        access.deleted(profile);
                    }
                }
            }
        });
    }

    public boolean write(JFrame frame, WorkspaceProfile expected, WorkspaceProfile replacement) {
        if (!access.acceptsSessions()) return false;
        return workspaceIo(frame, replacement == null ? "Delete Workspace" : "Save Workspace", () -> {
            if (replacement == null) workspaceProfiles.delete(expected);
            else workspaceProfiles.replace(expected, replacement);
            return workspaceProfiles.read();
        }).map(document -> {
            accept(frame, document);
            return true;
        }).orElse(false);
    }

}
