package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel;
import cz.auderis.audatty.app.semantic.SessionLocalActivityType;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import javax.swing.SwingUtilities;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Tracks forwarding startup failures and publishes their bounded diagnostics. */
final class SessionForwardingActivity {
    private final Set<String> failedForwardingRules = new HashSet<>();
    private final DefaultSessionSemanticModel semanticModel;
    private final Supplier<SessionConnectionAttempt> currentAttempt;
    private final Consumer<UserDiagnostic> reportDiagnostic;
    SessionForwardingActivity(DefaultSessionSemanticModel semanticModel, Supplier<SessionConnectionAttempt> currentAttempt,
                              Consumer<UserDiagnostic> reportDiagnostic) {
        this.semanticModel = semanticModel;
        this.currentAttempt = currentAttempt;
        this.reportDiagnostic = reportDiagnostic;
    }
    void reset() { failedForwardingRules.clear(); }

    void recordForwardingFailure(SessionConnectionAttempt attempt, SshShellSessionEvent event) {
        final Map<String, String> attributes = event.attributes();
        if (!SshShellSessionEvent.PORT_FORWARDING_STEP.equals(attributes.get("step"))
                || !"FAILED".equals(attributes.get("status"))) {
            return;
        }
        final String rule = attributes.getOrDefault("rule", "");
        failedForwardingRules.add(rule);
        if ("false".equals(attributes.get("showWarning"))) return;
        SwingUtilities.invokeLater(() -> {
            if (attempt == currentAttempt.get()) {
                if (!attempt.automaticResume) {
                    reportDiagnostic.accept(new UserDiagnostic(
                            "Port Forwarding Failure",
                            "Forwarding rule '" + rule + "' could not start. " + attributes.getOrDefault("guidance", "")));
                }
            }
        });
    }

    void recordPortForwardingActivity(ForwardingSummary forwarding) {
        if (forwarding.enabled() == 0) {
            return;
        }
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("enabledRules", Long.toString(forwarding.enabled()));
        attributes.put("localRules", Long.toString(forwarding.local()));
        attributes.put("remoteRules", Long.toString(forwarding.remote()));
        attributes.put("dynamicRules", Long.toString(forwarding.dynamic()));
        attributes.put("failedRules", Integer.toString(failedForwardingRules.size()));
        semanticModel.recordLocalActivity(SessionLocalActivityType.PORT_FORWARDING, "ssh-session", attributes);
    }

    record ForwardingSummary(long local, long remote, long dynamic) {
        static ForwardingSummary from(List<SshPortForwardingRule> rules) {
            return new ForwardingSummary(count(rules, SshPortForwardingKind.LOCAL),
                    count(rules, SshPortForwardingKind.REMOTE), count(rules, SshPortForwardingKind.DYNAMIC));
        }

        private static long count(List<SshPortForwardingRule> rules, SshPortForwardingKind kind) {
            return rules.stream().filter(rule -> rule.enabled() && rule.kind() == kind).count();
        }

        private long enabled() {
            return local + remote + dynamic;
        }
    }

}
