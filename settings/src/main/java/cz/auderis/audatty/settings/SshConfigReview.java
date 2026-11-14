package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.SshConfigCompatibility.Diagnostic;
import cz.auderis.audatty.settings.SshConfigCompatibility.Location;
import cz.auderis.audatty.settings.SshConfigCompatibility.Resolution;
import cz.auderis.audatty.settings.SshConfigCompatibility.Value;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Resolves one literal alias without changing the imported launch profile. */
final class SshConfigReview {
    private static final Location DEFAULT = new Location("OpenSSH default", 0);
    private static final Set<String> LOCAL_CODE = Set.of("proxycommand", "localcommand", "permitlocalcommand", "knownhostscommand");
    private static final Set<String> ROUTE_TRUST = Set.of("proxyjump", "proxyusefdpass", "hostkeyalias", "stricthostkeychecking",
            "userknownhostsfile", "globalknownhostsfile", "revokedhostkeys", "canonicalizehostname");
    private static final Set<String> AUTH = Set.of("certificatefile", "identityagent", "identitiesonly", "forwardagent",
            "addkeystoagent", "pkcs11provider", "securitykeyprovider", "preferredauthentications", "kbdinteractiveauthentication");
    private static final Set<String> MATCH_CRITERIA = Set.of("host", "originalhost", "user", "localuser");

    private final String alias;
    private final String localUser;
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private final LinkedHashMap<String, Location> identities = new LinkedHashMap<>();
    private Value host;
    private Value user;
    private Value port;

    SshConfigReview(String alias, String localUser) {
        this.alias = alias.toLowerCase(Locale.ROOT);
        this.localUser = localUser;
    }

    void apply(List<Entry> file) {
        boolean active = true;
        for (Entry entry : file) {
            if (!entry.directive().valid()) {
                if (active) {
                    diagnostic(entry, "invalid syntax");
                }
                continue;
            }
            var arguments = entry.directive().arguments();
            switch (entry.directive().name()) {
                case "host" -> active = matches(alias, arguments, true);
                case "match" -> active = match(entry, arguments);
                case "include" -> {
                    if (active) {
                        if (entry.problem() != null) {
                            diagnostic(entry, entry.problem());
                        }
                        entry.included().forEach(this::apply);
                    }
                }
                default -> {
                    if (active) {
                        apply(entry, arguments);
                    }
                }
            }
        }
    }

    private boolean match(Entry entry, List<String> arguments) {
        if (arguments.size() == 1 && arguments.getFirst().equalsIgnoreCase("all")) {
            return true;
        }
        boolean matched = !arguments.isEmpty();
        for (int i = 0; i < arguments.size();) {
            String predicate = arguments.get(i++).toLowerCase(Locale.ROOT);
            boolean negated = predicate.startsWith("!");
            String type = negated ? predicate.substring(1) : predicate;
            if (!MATCH_CRITERIA.contains(type) || i == arguments.size()) {
                diagnostic(entry, type.equals("exec") ? "local command, never evaluated" : "condition outside the safe first-pass subset");
                return false;
            }
            String value = switch (type) {
                case "host" -> host == null ? alias : host.value();
                case "originalhost" -> alias;
                case "user" -> user == null ? localUser : user.value();
                case "localuser" -> localUser;
                default -> throw new IllegalStateException();
            };
            boolean hostPattern = type.equals("host") || type.equals("originalhost");
            boolean holds = matches(value, List.of(arguments.get(i++).split(",")), hostPattern);
            matched &= holds != negated;
        }
        return matched;
    }

    private void apply(Entry entry, List<String> arguments) {
        String key = entry.directive().name();
        switch (key) {
            case "hostname", "user", "port", "identityfile" -> {
                if (arguments.size() != 1 || arguments.getFirst().isBlank()) {
                    diagnostic(entry, "invalid value");
                    return;
                }
                applyValue(entry, key, arguments.getFirst());
            }
            default -> {
                String detail = LOCAL_CODE.contains(key) ? "local command capability, never executed"
                        : ROUTE_TRUST.contains(key) ? "route or trust directive, unavailable to this import"
                        : AUTH.contains(key) ? "authentication directive, unavailable to this import"
                        : "unsupported directive";
                diagnostic(entry, detail);
            }
        }
    }

    private void applyValue(Entry entry, String key, String argument) {
        switch (key) {
            case "hostname", "user" -> {
                if (key.equals("hostname") && argument.contains("%")) {
                    argument = argument.replace("%h", alias);
                }
                if (argument.contains("%") || argument.codePoints().anyMatch(c -> Character.isWhitespace(c)
                        || Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)) {
                    diagnostic(entry, "unsupported or invalid value");
                } else if (key.equals("hostname") && host == null) {
                    host = new Value(argument.toLowerCase(Locale.ROOT), entry.location());
                } else if (key.equals("user") && user == null) {
                    user = new Value(argument, entry.location());
                }
            }
            case "port" -> {
                try {
                    int candidate = Integer.parseInt(argument);
                    if (candidate < 1 || candidate > 65_535) {
                        throw new NumberFormatException();
                    }
                    if (port == null) {
                        port = new Value(Integer.toString(candidate), entry.location());
                    }
                } catch (NumberFormatException invalid) {
                    diagnostic(entry, "invalid numeric port");
                }
            }
            case "identityfile" -> {
                if (argument.contains("${") || argument.contains("%")) {
                    diagnostic(entry, "identity tokens are not expanded in this review");
                }
                if (identities.size() < 32 || identities.containsKey(argument)) {
                    identities.putIfAbsent(argument, entry.location());
                } else {
                    diagnostic(entry, "additional identities omitted");
                }
            }
            default -> throw new IllegalStateException();
        }
    }

    Resolution result(SshConfigHost legacy) {
        List<Location> identityFiles = identities.entrySet().stream()
                .filter(item -> !"none".equalsIgnoreCase(item.getKey())).map(Map.Entry::getValue).toList();
        boolean identityDiffers = legacy.identityFile().isBlank() ? !identityFiles.isEmpty()
                : identityFiles.isEmpty() || identities.size() != 1 || !identities.containsKey(legacy.identityFile());
        return new Resolution(host == null ? new Value(alias, DEFAULT) : host,
                user == null ? new Value(localUser, DEFAULT) : user,
                port == null ? new Value("22", DEFAULT) : port,
                identityFiles, identityDiffers, diagnostics.stream().distinct().toList());
    }

    private void diagnostic(Entry entry, String detail) {
        if (diagnostics.size() < 128) {
            diagnostics.add(new Diagnostic(entry.directive().name(), detail, entry.location()));
        } else if (diagnostics.size() == 128) {
            diagnostics.add(new Diagnostic("configuration", "additional diagnostics omitted", entry.location()));
        }
    }

    static boolean matches(String value, List<String> patterns, boolean insensitive) {
        String candidate = insensitive ? value.toLowerCase(Locale.ROOT) : value;
        boolean found = false;
        for (String pattern : patterns) {
            boolean negative = pattern.startsWith("!");
            String term = negative ? pattern.substring(1) : pattern;
            if (wildcard(candidate, insensitive ? term.toLowerCase(Locale.ROOT) : term)) {
                if (negative) {
                    return false;
                }
                found = true;
            }
        }
        return found;
    }

    private static boolean wildcard(String value, String pattern) {
        int i = 0;
        int p = 0;
        int star = -1;
        int resume = 0;
        while (i < value.length()) {
            if (p < pattern.length() && pattern.charAt(p) == '*') {
                star = p++;
                resume = i;
            } else if (p < pattern.length() && (pattern.charAt(p) == '?' || pattern.charAt(p) == value.charAt(i))) {
                i++;
                p++;
            } else if (star >= 0) {
                p = star + 1;
                i = ++resume;
            } else {
                return false;
            }
        }
        while (p < pattern.length() && pattern.charAt(p) == '*') {
            p++;
        }
        return p == pattern.length();
    }

    record Entry(SshConfigSyntax.Directive directive, Location location, List<List<Entry>> included, String problem) {}
}
