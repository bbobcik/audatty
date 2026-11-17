package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.connection.SavedConnectionAdmission;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;
import cz.auderis.audatty.settings.SavedServerProfile;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Applies desktop review and authorization to source-qualified saved connections. */
public final class SavedConnectionDesktopFlow {
    public interface Diagnostics {
        void report(JFrame owner, String operation, String reason, String recovery);
    }

    public interface OpenSession {
        Optional<ActiveSessionNode> open(JFrame owner, SavedConnectionAdmission.Target target, boolean activate);
    }

    private final Supplier<SavedConnectionAdmission> admission;
    private final BooleanSupplier acceptsSessions;
    private final BooleanSupplier canLeaveEditor;
    private final Diagnostics diagnostics;
    private final OpenSession openSession;

    public SavedConnectionDesktopFlow(Supplier<SavedConnectionAdmission> admission, BooleanSupplier acceptsSessions,
                               BooleanSupplier canLeaveEditor, Diagnostics diagnostics, OpenSession openSession) {
        this.admission = admission;
        this.acceptsSessions = acceptsSessions;
        this.canLeaveEditor = canLeaveEditor;
        this.diagnostics = diagnostics;
        this.openSession = openSession;
    }

    public Optional<SavedConnectionAdmission.Target> resolve(JFrame frame, ConnectionOpenIntent intent, boolean activate,
                                                      BooleanSupplier permitted) {
        if (!acceptsSessions.getAsBoolean() || !permitted.getAsBoolean() || (activate && !canLeaveEditor.getAsBoolean())) return Optional.empty();
        var decision = admission.get().resolve(intent.profile(), () -> acceptsSessions.getAsBoolean() && permitted.getAsBoolean());
        if (decision.status() == SavedConnectionAdmission.Status.UNAVAILABLE) {
            diagnostics.report(frame, "Open saved connection", "PROFILE_REFERENCE_UNAVAILABLE",
                    "The connection reference is unavailable or ambiguous. Open Find Saved Connections and select a current profile by source.");
        } else if (decision.status() == SavedConnectionAdmission.Status.STALE) {
            diagnostics.report(frame, "Open file inventory profile", "INVENTORY_NOT_CURRENT",
                    "The file inventory profile is unavailable or stale. Refresh the source and select the profile again.");
        }
        return decision.target();
    }

    public Optional<ActiveSessionNode> open(JFrame frame, ConnectionOpenIntent intent) {
        return resolve(frame, intent, true, () -> true)
                .flatMap(target -> openSession.open(frame, target, true));
    }

    public Optional<ActiveSessionNode> review(JFrame frame, ConnectionOpenIntent intent, boolean activate) {
        var target = resolve(frame, intent, activate, () -> true).orElse(null);
        if (target == null) return Optional.empty();
        return review(frame, target, activate);
    }

    public Optional<ActiveSessionNode> review(JFrame frame, SavedConnectionAdmission.Target target, boolean activate) {
        Object[] options = { "Connect", "Cancel" };
        var destination = new javax.swing.JTextField(endpoint(target.profile()));
        destination.setEditable(false);
        int response = ResizableOptionPane.showOptionDialog(frame,
                new Object[]{"Connect to this saved profile?", destination, "Environment: " + target.environment()},
                "Open Saved Connection", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[1]);
        if (response != 0 || !acceptsSessions.getAsBoolean()) return Optional.empty();
        var status = admission.get().revalidate(target);
        if (status == SavedConnectionAdmission.Status.STALE) {
            diagnostics.report(frame, "Open file inventory profile", "INVENTORY_NOT_CURRENT",
                    "The file inventory profile is unavailable or stale. Refresh the source and select the profile again.");
            return Optional.empty();
        }
        if (status != SavedConnectionAdmission.Status.CURRENT) {
            diagnostics.report(frame, "Open saved connection", "PROFILE_CHANGED_DURING_REVIEW",
                    "The profile changed during review. Select the current profile and review its destination again.");
            return Optional.empty();
        }
        return openSession.open(frame, target, activate);
    }

    public static String endpoint(SavedServerProfile profile) {
        String host = profile.host();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
        return (profile.username().isBlank() ? "" : profile.username() + "@") + host + ":" + profile.port();
    }

}
