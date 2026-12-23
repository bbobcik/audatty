package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ReviewedSshRouteDialog;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.guard.SafetyNet;
import cz.auderis.audatty.app.guard.SafetyNetCommand;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.guard.SafetyNetDialog;
import cz.auderis.audatty.app.gui.guard.SafetyNetWatch;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshReviewedRoute;
import cz.auderis.audatty.ssh.guard.GuardLogin;
import cz.auderis.audatty.ssh.guard.GuardState;
import java.awt.Component;
import java.awt.Window;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import javax.swing.JOptionPane;
import org.slf4j.Logger;

/**
 * The lockout safety nets of the open sessions.
 * Every login uses the sign-in of the session's profile and accepts only the host key that the session verified.
 * Nothing is stored: a countdown is found again on the server.
 */
final class DesktopSafetyNets {
    interface Desktop {
        boolean acceptsSessions();
        boolean isOpen(ActiveSessionNode session);
        Optional<ServerNode> profileFor(Object target);
        Optional<SshConnectionParameters> parameters(Window owner, ServerNode server, BooleanSupplier permitted);
        /** Shows the route review and returns the parameters with the approved route. */
        Optional<SshConnectionParameters> reviewRoute(Window owner, SshConnectionParameters destination,
                                                     BooleanSupplier current, ReviewedSshRouteDialog.Prefill prefill);
        Window windowFor(ActiveSessionNode session);
        void problem(Component owner, String operation, String reason, String recovery);
        void refreshActions();
    }

    /**
     * What a new login is compared with: the verified connection of the session.
     *
     * @param path     the verified hops of a routed session, the destination last, or empty for a direct one
     * @param keyFiles the private key files last chosen for the bastions, which are paths and no secrets
     */
    private record Origin(String host, int port, String account, String fingerprint, String route,
                          List<SshConnectionBinding.Hop> path, List<String> keyFiles) {
        boolean routed() {
            return !path.isEmpty();
        }

        String target() {
            return account + "@" + host + ":" + port + (routed() ? " over " + route : "");
        }

        private List<SshConnectionBinding.Hop> bastions() {
            return path.subList(0, path.size() - 1);
        }

        ReviewedSshRouteDialog.Prefill prefill() {
            var rows = new ArrayList<ReviewedSshRouteDialog.Prefill.Row>();
            for (int index = 0; index < bastions().size(); index++) {
                var hop = bastions().get(index);
                rows.add(new ReviewedSshRouteDialog.Prefill.Row(hop.host(), hop.port(), hop.account(),
                        hop.hostKeyFingerprint(), index < keyFiles.size() ? keyFiles.get(index) : ""));
            }
            return new ReviewedSshRouteDialog.Prefill(route, rows, fingerprint);
        }

        /** True when the reviewed route leads over the same hops, with the same accounts and host keys. */
        boolean matches(SshReviewedRoute reviewed) {
            if (reviewed == null) return !routed();
            var hops = new ArrayList<>(reviewed.bastions());
            hops.add(reviewed.destination());
            if (hops.size() != path.size()) return false;
            for (int index = 0; index < path.size(); index++) {
                var hop = hops.get(index);
                var verified = path.get(index);
                if (!hop.host().equalsIgnoreCase(verified.host()) || hop.port() != verified.port()
                        || !hop.account().equals(verified.account())
                        || !hop.verifiedHostFingerprint().equals(verified.hostKeyFingerprint())) return false;
            }
            return true;
        }
    }

    private static final Duration FIRST_CHECK = Duration.ofSeconds(3);

    private final Desktop desktop;
    private final GuardLogin logins;
    private final Logger log;
    private final SecureRandom random = new SecureRandom();
    private final Map<ActiveSessionNode, SafetyNetWatch> watches = new HashMap<>();

    DesktopSafetyNets(Desktop desktop, GuardLogin logins, Logger log) {
        this.desktop = desktop;
        this.logins = logins;
        this.log = log;
    }

    boolean available(ActiveSessionNode session) {
        return watching(session) || session.coordinator().captureInputTarget().getAsBoolean();
    }

    /** True while a countdown that Audatty started or found may still run for this session. */
    boolean watching(ActiveSessionNode session) {
        var watch = watches.get(session);
        return watch != null && watch.counting();
    }

    boolean anyWatching() {
        return watches.values().stream().anyMatch(SafetyNetWatch::counting);
    }

    void open(ActiveSessionNode session) {
        if (watching(session)) {
            watches.get(session).show();
            return;
        }
        var owner = desktop.windowFor(session);
        var current = session.coordinator().captureInputTarget();
        var binding = session.coordinator().executionContext().binding().orElse(null);
        if (binding == null || !current.getAsBoolean()) {
            problem(owner, "SAFETY_NET_NOT_CONNECTED", "Connect the session, then start the safety net.");
            return;
        }
        boolean routed = !binding.routeName().isEmpty();
        var origin = new Origin(binding.host(), binding.port(), binding.account(),
                binding.hostKey().identity().keyDetails().fingerprint(), binding.routeName(),
                routed ? binding.verifiedPath() : List.of(), new ArrayList<>());
        var server = desktop.profileFor(session).orElse(null);
        if (server == null) {
            problem(owner, "SAFETY_NET_NO_PROFILE", "Save the connection as a profile, so that new logins can use its sign-in.");
            return;
        }
        var setup = SafetyNetDialog.setup(owner, origin.target(), List.of(SafetyNetCommand.Kind.SSH_SERVER),
                origin.account().equals("root")).orElse(null);
        if (setup == null || !desktop.isOpen(session)) return;
        if (setup.findRunning()) {
            find(session, server, origin, setup);
        } else {
            arm(session, origin, setup, current);
        }
    }

    private void arm(ActiveSessionNode session, Origin origin, SafetyNetDialog.Setup setup, BooleanSupplier current) {
        var owner = desktop.windowFor(session);
        SafetyNetCommand command;
        try {
            command = SafetyNetCommand.create(setup.kind(), setup.elevation(), origin.account(), setup.countdown(), random);
        } catch (IllegalArgumentException unsupported) {
            problem(owner, "SAFETY_NET_ACCOUNT_UNSUPPORTED",
                    "The account name cannot be sent to every shell unchanged. Use another account.");
            return;
        }
        var lines = new ArrayList<String>();
        lines.add("Server: " + origin.target());
        lines.add("Saved on the server: sshd_config and the folder sshd_config.d.");
        lines.add("Without Keep Change within " + setup.countdown().toMinutes()
                + " minutes, the server puts them back and restarts the SSH server.");
        setup.portAfter().ifPresent(port -> lines.add("Test Login and Keep Change sign in on port " + port + "."));
        lines.add("The command must run in a shell on this server, not after a nested ssh or in a container.");
        lines.add("Read the terminal after sending. It names files that the safety net does not protect.");
        lines.add("To restore by hand, also on the console, write down: " + command.restoreByHand());
        if (!SafetyNetDialog.review(owner, lines, command.text())) return;
        if (!desktop.isOpen(session) || !current.getAsBoolean()) {
            problem(owner, "SAFETY_NET_SESSION_CHANGED",
                    "The session reconnected or closed after the review, so nothing was sent. Start again.");
            return;
        }
        // Paste inspection may refuse the text; then no countdown exists and nothing is watched.
        if (!session.coordinator().submitSnippetText(command.text(), true, current)) return;
        watch(session, origin, new SafetyNetWatch.Subject(command.id(), setup.kind().code(), origin.target(),
                command.restoreByHand(), setup.portAfter(), !origin.routed()), FIRST_CHECK);
    }

    private void find(ActiveSessionNode session, ServerNode server, Origin origin, SafetyNetDialog.Setup setup) {
        var owner = desktop.windowFor(session);
        var parameters = signIn(owner, server, origin).orElse(null);
        if (parameters == null) return;
        SafetyNetDialog.await(owner,
                () -> logins.activeId(parameters, origin.fingerprint(), () -> !Thread.currentThread().isInterrupted()),
                found -> {
                    if (!desktop.isOpen(session) || watching(session)) return;
                    if (found.isEmpty()) {
                        log.info("{} none running on the server", SafetyNetWatch.OPERATION);
                        ResizableOptionPane.showMessageDialog(owner, "No safety net runs on this server.",
                                SafetyNetWatch.OPERATION, JOptionPane.INFORMATION_MESSAGE);
                        return;
                    }
                    var id = found.orElseThrow();
                    watch(session, origin, new SafetyNetWatch.Subject(id, "unknown", origin.target(),
                            setup.elevation().command("sh /var/lib/audatty-guard/" + id + "/restore.sh"),
                            setup.portAfter(), !origin.routed()), Duration.ZERO);
                },
                failure -> {
                    log.info("{} search failed cause={}", SafetyNetWatch.OPERATION, failure.getClass().getSimpleName());
                    problem(owner, SafetyNet.Reason.LOGIN_FAILED.code(), SafetyNet.Reason.LOGIN_FAILED.recovery());
                });
    }

    private void watch(ActiveSessionNode session, Origin origin, SafetyNetWatch.Subject subject, Duration delay) {
        var previous = watches.remove(session);
        if (previous != null) previous.dispose();
        var watch = new SafetyNetWatch(log, System::nanoTime, subject, desktop.windowFor(session),
                check -> prepare(session, origin, subject, check), () -> refresh(session));
        watches.put(session, watch);
        watch.start(delay);
    }

    private Optional<Callable<GuardState>> prepare(ActiveSessionNode session, Origin origin,
                                                   SafetyNetWatch.Subject subject, SafetyNet.Check check) {
        if (!desktop.isOpen(session) || !desktop.acceptsSessions()) return Optional.empty();
        var server = desktop.profileFor(session).orElse(null);
        if (server == null) {
            problem(desktop.windowFor(session), "SAFETY_NET_NO_PROFILE",
                    "The profile of this session is gone. Test a login with another client, or restore by hand.");
            return Optional.empty();
        }
        var parameters = signIn(desktop.windowFor(session), server, origin).orElse(null);
        if (parameters == null) return Optional.empty();
        var ports = ports(check, origin.port(), subject.portAfter());
        return Optional.of(() -> {
            IOException failed = null;
            for (int port : ports) {
                try {
                    return logins.run(onPort(parameters, port), origin.fingerprint(), subject.id(), check.action(),
                            () -> !Thread.currentThread().isInterrupted());
                } catch (InterruptedIOException cancelled) {
                    throw cancelled;
                } catch (IOException failure) {
                    failed = failure;
                }
            }
            throw failed;
        });
    }

    /** A test and a confirmation must prove the new port; the other checks accept the old one too. */
    static List<Integer> ports(SafetyNet.Check check, int before, OptionalInt after) {
        if (after.isEmpty() || after.getAsInt() == before) return List.of(before);
        return switch (check) {
            case TEST, KEEP -> List.of(after.getAsInt());
            case RESTORE -> List.of(after.getAsInt(), before);
            case START, DEADLINE -> List.of(before, after.getAsInt());
        };
    }

    private Optional<SshConnectionParameters> signIn(Window owner, ServerNode server, Origin origin) {
        var parameters = desktop.parameters(owner, server, desktop::acceptsSessions).orElse(null);
        if (parameters == null) return Optional.empty();
        if (!parameters.host().equalsIgnoreCase(origin.host()) || parameters.port() != origin.port()
                || !parameters.username().equals(origin.account())) {
            return changedTarget(owner, "The profile no longer matches this session, so no login was made. "
                    + "Restore the profile and try again.");
        }
        if (!origin.routed()) return Optional.of(parameters);
        var reviewed = desktop.reviewRoute(owner, parameters, desktop::acceptsSessions, origin.prefill()).orElse(null);
        if (reviewed == null) return Optional.empty();
        if (!origin.matches(reviewed.reviewedRoute())) {
            return changedTarget(owner, "The reviewed route differs from the route of the session, so no login was made. "
                    + "Keep the hops, accounts and fingerprints of the session.");
        }
        origin.keyFiles().clear();
        for (var hop : reviewed.reviewedRoute().bastions()) {
            origin.keyFiles().add(hop.authentication() instanceof SshAuthentication.PublicKeyFile key
                    ? key.privateKeyFile().toString() : "");
        }
        return Optional.of(reviewed);
    }

    private Optional<SshConnectionParameters> changedTarget(Window owner, String recovery) {
        problem(owner, "SAFETY_NET_TARGET_CHANGED", recovery);
        return Optional.empty();
    }

    /** Only the destination moves to another port; every hop keeps its address and its fingerprint. */
    static SshConnectionParameters onPort(SshConnectionParameters parameters, int port) {
        var route = parameters.reviewedRoute();
        if (route != null) {
            var last = route.destination();
            route = new SshReviewedRoute(route.name(), route.bastions(), new SshReviewedRoute.Hop(last.host(), port,
                    last.account(), last.verifiedHostFingerprint(), last.authentication()), route.stillApproved());
        }
        return new SshConnectionParameters(parameters.host(), port, parameters.username(), parameters.authentication(),
                parameters.antiIdlePolicy(), parameters.keepalivePolicy(), parameters.portForwardingRules(), route);
    }

    private void refresh(ActiveSessionNode session) {
        var watch = watches.get(session);
        if (watch == null) return;
        if (!desktop.isOpen(session)) {
            // The countdown goes on without the session; a new session finds it on the server.
            watches.remove(session);
            session.view().setSafetyNet("");
            watch.dispose();
            return;
        }
        var badge = watch.badge();
        if (session.view().setSafetyNet(badge)) desktop.refreshActions();
    }

    /** The desktop logs the reason with the same recovery text that it shows. */
    private void problem(Component owner, String reason, String recovery) {
        desktop.problem(owner, SafetyNetWatch.OPERATION, reason, recovery);
    }
}
