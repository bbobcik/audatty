package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Entry;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Layer;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Origin;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Ownership;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Reason;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.SourceState;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.UnsupportedDirective;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Projects the current launch resolver without adding a second source precedence model. */
public final class EffectiveConnectionExplainer {

    private static final Origin DEFAULT = new Origin(Layer.DEFAULT, "internal", "default", "Audatty default", Ownership.AUDATTY);
    private static final Origin APPLICATION = new Origin(Layer.APPLICATION, "internal", "application", "Application", Ownership.AUDATTY);

    private EffectiveConnectionExplainer() { }

    public static EffectiveConnectionExplanation explain(
            ApplicationSettings settings, List<ConnectionGroup> ancestors, SavedServerProfile profile,
            String sourceId, SshConfigHost imported, boolean hasLocalOverlay,
            List<UnsupportedDirective> sourceDirectives
    ) {
        ProfileIdentity identity = new ProfileIdentity(sourceId, profile.id());
        Origin local = new Origin(Layer.PROFILE, sourceId, profile.id(), "Saved profile", Ownership.AUDATTY);
        Origin external = new Origin(Layer.IMPORT, sourceId, profile.id(), "OpenSSH config", Ownership.EXTERNAL_READ_ONLY);
        Origin overlay = new Origin(Layer.OVERLAY, "internal", profile.id(), "Audatty overlay", Ownership.AUDATTY);
        Origin profileSettings = imported == null ? local : hasLocalOverlay ? overlay : DEFAULT;

        var terminalOrigins = new EnumMap<TerminalOption, Origin>(TerminalOption.class);
        Origin[] authOrigins = {DEFAULT, DEFAULT};
        var resolved = EffectiveConnectionSettings.resolve(settings, ancestors, profile, (group, terminal, auth) -> {
            Origin origin = group == null ? profileSettings
                    : new Origin(Layer.GROUP, sourceId, group.id(), group.name(), Ownership.AUDATTY);
            for (TerminalOption option : TerminalOption.values()) {
                if (option.override.apply(terminal) != null) {
                    terminalOrigins.put(option, origin);
                }
            }
            if (auth.authentication() != null) {
                authOrigins[0] = imported != null && group == null
                        ? importedOrigin(imported, "IdentityFile", external) : origin;
            }
            if (!auth.privateKeyFile().isBlank()) {
                authOrigins[1] = imported != null && group == null ? external : origin;
            }
        });

        var entries = new ArrayList<Entry>();
        entries.add(entry("ssh.host", "Host", profile.host(), importedOrigin(imported, "HostName", external, local)));
        entries.add(entry("ssh.port", "Port", profile.port(), importedOrigin(imported, "Port", external, local)));
        entries.add(entry("ssh.username", "User", profile.username(), importedOrigin(imported, "User", external, local)));
        entries.add(entry("ssh.auth.method", "Authentication", resolved.authentication(), authOrigins[0]));
        entries.add(entry("ssh.auth.privateKeyFile", "Private key file",
                resolved.privateKeyFile().isBlank() ? "Not configured" : "Configured path hidden", authOrigins[1]));
        entries.add(entry("ssh.startupCommand", "Startup command",
                profile.startupCommand().isBlank() ? "Not configured" : "Stored value, launch leaves it unused",
                imported == null ? local : DEFAULT));
        entries.add(entry("ssh.keepalive", "SSH keepalive",
                interval(profile.keepaliveSettings().enabled(), profile.keepaliveSettings().intervalSeconds()), profileSettings));
        var idle = profile.antiIdleSettings();
        entries.add(entry("ssh.antiIdle", "Shell anti-idle",
                interval(idle.enabled() && !idle.sequence().isEmpty(), idle.intervalSeconds()), profileSettings));
        entries.add(entry("ssh.forwarding", "Port forwarding rules",
                profile.portForwardingRules().stream().filter(PortForwardingRule::enabled).count()
                        + " enabled / " + profile.portForwardingRules().size() + " configured", profileSettings));
        entries.add(entry("presentation.title", "Presentation title", profile.presentationTitle(), profileSettings));
        entries.add(entry("mcp.access.preset", "MCP access", profile.mcpAccessPreset(), profileSettings));
        if (imported != null) {
            imported.review().ifPresent(review -> addOpenSshReview(review, profile, external, entries));
        }
        for (TerminalOption option : TerminalOption.values()) {
            entries.add(entry(option.id, option.label, option.value.apply(resolved.terminalPreferences()),
                    terminalOrigins.getOrDefault(option, APPLICATION)));
        }

        var unsupported = new ArrayList<UnsupportedDirective>(sourceDirectives);
        if (imported != null) {
            boolean reviewed = imported.review().isPresent();
            if (reviewed) {
                unsupported.removeIf(directive -> reviewedDirective(directive.name()));
            }
            for (String raw : imported.unsupportedDirectives()) {
                SshConfigParser.directiveName(raw).ifPresent(name -> {
                    if (reviewed && reviewedDirective(name)) {
                        return;
                    }
                    Reason reason = switch (name.toLowerCase(Locale.ROOT)) {
                        case "match" -> Reason.CONDITIONAL_SCOPE_UNSUPPORTED;
                        case "port" -> raw.indexOf('=') >= 0 ? Reason.UNSUPPORTED : Reason.INVALID;
                        default -> Reason.UNSUPPORTED;
                    };
                    unsupported.add(new UnsupportedDirective(name, reason));
                });
            }
        }
        return new EffectiveConnectionExplanation(identity, profile.name(),
                imported == null ? SourceState.LOCAL : SourceState.IMPORTED_SNAPSHOT,
                entries, unsupported.stream().distinct().toList());
    }

    private static boolean reviewedDirective(String name) {
        return name.equalsIgnoreCase("Match") || name.equalsIgnoreCase("Include");
    }

    private static void addOpenSshReview(SshConfigCompatibility.Resolution review, SavedServerProfile profile,
                                        Origin external, List<Entry> entries) {
        addReviewedValue(entries, external, "host", "Host", review.host(), profile.host());
        addReviewedValue(entries, external, "port", "Port", review.port(), Integer.toString(profile.port()));
        addReviewedValue(entries, external, "user", "User", review.user(), profile.username());
        int i = 0;
        for (var identity : review.identityFiles()) {
            entries.add(entry("openssh.review.identity." + ++i, "OpenSSH review · Identity file",
                    review.identityDiffers() ? "Configured path hidden · differs from Audatty launch" : "Configured path hidden",
                    reviewOrigin(external, identity)));
        }
        if (review.identityDiffers() && review.identityFiles().isEmpty()) {
            entries.add(entry("openssh.review.identity", "OpenSSH review · Identity file",
                    "No configured key · differs from Audatty launch", external));
        }
        for (var diagnostic : review.diagnostics()) {
            entries.add(entry("openssh.review.diagnostic." + ++i, "OpenSSH review · " + diagnostic.directive(),
                    diagnostic.detail(), reviewOrigin(external, diagnostic.origin())));
        }
    }

    private static void addReviewedValue(List<Entry> entries, Origin external, String key, String label,
                                         SshConfigCompatibility.Value reviewed, String launch) {
        String evaluated = reviewed.value().equals(launch) ? reviewed.value() : "Differs: " + reviewed.value();
        entries.add(entry("openssh.review." + key, "OpenSSH review · " + label,
                evaluated, reviewOrigin(external, reviewed.origin())));
    }

    private static Origin reviewOrigin(Origin external, SshConfigCompatibility.Location location) {
        return new Origin(external.layer(), external.sourceId(), external.targetId(), location.label(), external.ownership());
    }

    private static Origin importedOrigin(SshConfigHost imported, String field, Origin external, Origin local) {
        return imported == null ? local : importedOrigin(imported, field, external);
    }

    private static Origin importedOrigin(SshConfigHost imported, String field, Origin external) {
        if (imported.explicitFields().contains(field)) {
            return external;
        }
        if (field.equals("HostName")) {
            return new Origin(Layer.IMPORT, external.sourceId(), external.targetId(), "OpenSSH Host alias", Ownership.EXTERNAL_READ_ONLY);
        }
        return DEFAULT;
    }

    private static String interval(boolean enabled, int seconds) {
        return enabled ? "Every " + seconds + " s" : "Disabled";
    }

    private static Entry entry(String id, String label, Object value, Origin origin) {
        String display = switch (value) {
            case null -> "";
            case Enum<?> option -> option.name().toLowerCase(Locale.ROOT).replace('_', ' ');
            default -> value.toString();
        };
        return new Entry(id, label, display.isBlank() ? "Not set" : display, origin);
    }

    private enum TerminalOption {
        FONT("terminal.font.family", "Font family", TerminalPreferences::fontFamily, InheritableTerminalPreferences::fontFamily),
        FACE("terminal.font.face", "Font style",
                preferences -> preferences.fontFace() == null ? "Regular" : preferences.fontFace(),
                preferences -> preferences.fontFace() != null ? preferences.fontFace() : preferences.fontFamily()),
        SIZE("terminal.font.size", "Font size", TerminalPreferences::fontSize, InheritableTerminalPreferences::fontSize),
        THEME("terminal.theme", "Theme", TerminalPreferences::theme, InheritableTerminalPreferences::theme),
        CURSOR("terminal.cursor.style", "Cursor style", TerminalPreferences::cursorStyle, InheritableTerminalPreferences::cursorStyle),
        FONT_RENDERING("terminal.font.rendering", "Font rendering", TerminalPreferences::fontRenderingMode, InheritableTerminalPreferences::fontRenderingMode),
        SCROLLBACK("terminal.scrollback.size", "Scrollback lines", TerminalPreferences::scrollbackSize, InheritableTerminalPreferences::scrollbackSize),
        PASTE("terminal.paste.policy", "Paste policy", TerminalPreferences::pastePolicy, InheritableTerminalPreferences::pastePolicy),
        BORDER_COLOR("terminal.border.color", "Border color", TerminalPreferences::borderColor, InheritableTerminalPreferences::borderColor),
        BORDER_SIZE("terminal.border.size", "Border size", TerminalPreferences::borderSize, InheritableTerminalPreferences::borderSize),
        TINT_COLOR("terminal.tint.color", "Tint color", TerminalPreferences::tintColor, InheritableTerminalPreferences::tintColor),
        TINT_STRENGTH("terminal.tint.strength", "Tint strength", TerminalPreferences::tintStrength, InheritableTerminalPreferences::tintStrength),
        PARSER("terminal.parser.plugin", "Terminal parser", TerminalPreferences::parserPluginId, InheritableTerminalPreferences::parserPluginId);

        private final String id;
        private final String label;
        private final Function<TerminalPreferences, Object> value;
        private final Function<InheritableTerminalPreferences, Object> override;

        TerminalOption(String id, String label, Function<TerminalPreferences, Object> value,
                       Function<InheritableTerminalPreferences, Object> override) {
            this.id = id;
            this.label = label;
            this.value = value;
            this.override = override;
        }
    }
}
