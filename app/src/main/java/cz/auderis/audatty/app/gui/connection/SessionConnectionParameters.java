package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.connection.SavedConnectionAdmission;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.connection.SwingSshAuthPrompt;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.dialog.SensitiveTextDialog;
import cz.auderis.audatty.settings.AntiIdleSettings;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.PortForwardingKind;
import cz.auderis.audatty.settings.PortForwardingRule;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SshKeepaliveSettings;
import cz.auderis.audatty.ssh.SshAntiIdlePolicy;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshKeepalivePolicy;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import org.slf4j.Logger;

import javax.swing.JOptionPane;
import java.awt.Window;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Resolves credentials and transport policies for a desktop connection attempt. */
public final class SessionConnectionParameters {
    private final BiPredicate<Window, ServerNode> inventoryAdmission;
    private final Function<ServerNode, EffectiveConnectionSettings> effectiveSettings;
    private final Logger log;

    public SessionConnectionParameters(BiPredicate<Window, ServerNode> inventoryAdmission,
                                Function<ServerNode, EffectiveConnectionSettings> effectiveSettings, Logger log) {
        this.inventoryAdmission = inventoryAdmission;
        this.effectiveSettings = effectiveSettings;
        this.log = log;
    }

    public Optional<SshConnectionParameters> resolve(Window frame, ServerNode serverNode, BooleanSupplier loginPermitted,
                                               SavedConnectionAdmission.Target target) {
        if (!inventoryAdmission.test(frame, serverNode)) return Optional.empty();
        SavedServerProfile profile = target == null ? serverNode.profile() : target.profile();
        EffectiveConnectionSettings effective = target == null ? effectiveSettings.apply(serverNode) : target.settings();
        SshAuthentication authentication;
        if (effective.authentication() == SavedServerAuthentication.PUBLIC_KEY) {
            if (effective.privateKeyFile().isBlank()) {
                log.warn("Connection parameters rejected: private key file required serverId={} name={}", profile.id(), profile.name());
                ResizableOptionPane.showMessageDialog(frame, "Private key file is required.", "Validation Error", JOptionPane.ERROR_MESSAGE);
                return Optional.empty();
            }
            Path privateKeyPath = Path.of(effective.privateKeyFile());
            authentication = new SshAuthentication.PublicKeyFile(privateKeyPath, SwingSshAuthPrompt.passphrase(frame, loginPermitted));
        } else if (effective.authentication() == SavedServerAuthentication.KEYBOARD_INTERACTIVE) {
            authentication = new SshAuthentication.KeyboardInteractive(SwingSshAuthPrompt.challenge(frame, loginPermitted));
        } else {
            Optional<char[]> password = SensitiveTextDialog.promptPassword(frame, "SSH Password", "Password for " + profile.username() + "@" + profile.host());
            if (password.isEmpty()) {
                log.debug("Connection parameters cancelled while requesting password serverId={} name={}", profile.id(), profile.name());
                return Optional.empty();
            }
            char[] value = password.get();
            try {
                authentication = new SshAuthentication.Password(value);
            } finally {
                Arrays.fill(value, '\0');
            }
        }
        if (!inventoryAdmission.test(frame, serverNode) || !loginPermitted.getAsBoolean()) return Optional.empty();
        log.debug("Connection parameters resolved serverId={} host={} port={} username={} authentication={}", profile.id(), profile.host(), profile.port(), profile.username(), authentication.getClass().getSimpleName());
        return Optional.of(new SshConnectionParameters(profile.host(), profile.port(), profile.username(), authentication,
                antiIdle(profile.antiIdleSettings()), keepalive(profile.keepaliveSettings()), forwardingRules(profile.portForwardingRules())));
    }

    public static SshAntiIdlePolicy antiIdle(AntiIdleSettings settings) {
        AntiIdleSettings antiIdle = settings == null ? AntiIdleSettings.disabled() : settings;
        return new SshAntiIdlePolicy(antiIdle.enabled(), Duration.ofSeconds(antiIdle.intervalSeconds()), antiIdle.sequence());
    }

    public static SshKeepalivePolicy keepalive(SshKeepaliveSettings settings) {
        SshKeepaliveSettings keepalive = settings == null ? SshKeepaliveSettings.disabled() : settings;
        return new SshKeepalivePolicy(keepalive.enabled(), Duration.ofSeconds(keepalive.intervalSeconds()));
    }

    public static List<SshPortForwardingRule> forwardingRules(List<PortForwardingRule> rules) {
        if (rules == null || rules.isEmpty()) return List.of();
        return rules.stream().map(rule -> new SshPortForwardingRule(rule.name(), forwardingKind(rule.kind()),
                rule.enabled(), rule.bindHost(), rule.bindPort(), rule.targetHost(), rule.targetPort(),
                SshPortForwardingRule.StartupFailurePolicy.valueOf(rule.startupFailurePolicy().name()))).toList();
    }

    public static SshPortForwardingKind forwardingKind(PortForwardingKind kind) {
        return switch (kind) {
            case LOCAL -> SshPortForwardingKind.LOCAL;
            case REMOTE -> SshPortForwardingKind.REMOTE;
            case DYNAMIC -> SshPortForwardingKind.DYNAMIC;
        };
    }
}
