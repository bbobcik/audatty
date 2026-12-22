package cz.auderis.audatty.settings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The names and paths that differ between the supported Linux platforms.
 * The data describes distribution defaults and is fixed for each Audatty release, so no lookup depends on the current date.
 * A release is marked as supported while it receives standard or community long-term maintenance without a paid extension.
 */
public final class PlatformCatalog {
    public enum Platform {
        DEBIAN("debian", "Debian", "debian", "[1-9]\\d?", "12"),
        UBUNTU("ubuntu", "Ubuntu", "debian", "\\d{2}\\.\\d{2}", "24.04"),
        RHEL("rhel", "RHEL family", "rhel", "[1-9]\\d?", "9"),
        FEDORA("fedora", "Fedora", "rhel", "[1-9]\\d?", "44"),
        SUSE("suse", "SUSE", "suse", "[1-9]\\d?|tumbleweed", "15"),
        ALPINE("alpine", "Alpine", "alpine", "[1-9]\\d?\\.\\d{1,2}", "3.22"),
        ARCH("arch", "Arch", "arch", null, null);

        private final String id;
        private final String label;
        private final String family;
        private final Pattern versionForm;
        private final String versionExample;

        Platform(String id, String label, String family, String versionForm, String versionExample) {
            this.id = id;
            this.label = label;
            this.family = family;
            this.versionForm = versionForm == null ? null : Pattern.compile(versionForm);
            this.versionExample = versionExample;
        }

        public String id() { return id; }

        public String label() { return label; }

        /** An example version, or empty for a platform without versions. */
        public Optional<String> versionExample() { return Optional.ofNullable(versionExample); }
    }

    /** How a tag's version relates to the releases that this catalog knows. */
    public enum VersionState { KNOWN, MISSING, UNKNOWN, MALFORMED }

    private static final String PREFIX = "platform_";
    private static final String UNRECOGNIZED = "Unrecognized platform";

    private record Release(String version, boolean supported, Map<String, String> values) {}

    private static final Map<Platform, List<Release>> RELEASES = Map.of(
            Platform.DEBIAN, debian(), Platform.UBUNTU, ubuntu(), Platform.RHEL, rhel(), Platform.FEDORA, fedora(),
            Platform.SUSE, suse(), Platform.ALPINE, alpine(), Platform.ARCH, arch());

    private PlatformCatalog() {}

    public static Optional<Platform> find(String id) {
        for (var platform : Platform.values()) {
            if (platform.id.equals(id)) return Optional.of(platform);
        }
        return Optional.empty();
    }

    /**
     * The platform that a tag would state for a server with this ID and VERSION_ID in /etc/os-release.
     * Derived distributions are not guessed from others, because they number their versions differently.
     */
    public static Optional<TagPlatform> fromRelease(String id, String versionId) {
        var platform = switch (id) {
            case "debian" -> Platform.DEBIAN;
            case "ubuntu" -> Platform.UBUNTU;
            case "rhel", "centos", "rocky", "almalinux", "ol" -> Platform.RHEL;
            case "fedora" -> Platform.FEDORA;
            case "sles", "opensuse-leap", "opensuse-tumbleweed" -> Platform.SUSE;
            case "alpine" -> Platform.ALPINE;
            case "arch" -> Platform.ARCH;
            default -> null;
        };
        if (platform == null) return Optional.empty();
        var parts = versionId.split("\\.");
        String version = switch (platform) {
            case ARCH -> null;
            case UBUNTU, ALPINE -> parts.length < 2 ? null : parts[0] + "." + parts[1];
            case SUSE -> id.equals("opensuse-tumbleweed") ? "tumbleweed" : parts[0];
            default -> parts[0];
        };
        boolean usable = version != null && platform.versionForm.matcher(version).matches();
        return Optional.of(new TagPlatform(platform.id, usable ? version : null));
    }

    /** Whether both the platform and the form of its version are usable. */
    public static boolean recognizes(TagPlatform platform) {
        return platform != null && find(platform.id()).isPresent() && versionState(platform) != VersionState.MALFORMED;
    }

    /** For an unknown platform the state is {@link VersionState#UNKNOWN} or {@link VersionState#MISSING}. */
    public static VersionState versionState(TagPlatform platform) {
        String version = platform.version();
        if (version == null || version.isEmpty()) return VersionState.MISSING;
        var known = find(platform.id());
        if (known.isEmpty()) return VersionState.UNKNOWN;
        var form = known.get().versionForm;
        if (form == null || !form.matcher(version).matches()) return VersionState.MALFORMED;
        return release(known.get(), version).isPresent() ? VersionState.KNOWN : VersionState.UNKNOWN;
    }

    public static String label(TagPlatform platform) {
        if (!recognizes(platform)) return UNRECOGNIZED;
        String name = find(platform.id()).orElseThrow().label;
        return versionState(platform) == VersionState.MISSING ? name : name + " " + platform.version();
    }

    /**
     * The variables of a platform, or none when it is not recognized.
     * Without a version that the catalog knows, only values that every supported release shares are supplied.
     */
    public static Map<String, String> values(TagPlatform platform) {
        if (!recognizes(platform)) return Map.of();
        var known = find(platform.id()).orElseThrow();
        var state = versionState(platform);
        var values = state == VersionState.KNOWN
                ? release(known, platform.version()).orElseThrow().values() : shared(known);
        var result = new LinkedHashMap<String, String>();
        result.put(PREFIX + "id", known.id);
        result.put(PREFIX + "family", known.family);
        if (state != VersionState.MISSING) result.put(PREFIX + "version", platform.version());
        values.forEach((name, value) -> result.put(PREFIX + name, value));
        return Map.copyOf(result);
    }

    /** Every release of every platform; the version is null where a platform has none. */
    static List<TagPlatform> releases() {
        var result = new ArrayList<TagPlatform>();
        for (var platform : Platform.values()) {
            RELEASES.get(platform).forEach(release -> result.add(new TagPlatform(platform.id, release.version())));
        }
        return List.copyOf(result);
    }

    private static Optional<Release> release(Platform platform, String version) {
        return RELEASES.get(platform).stream().filter(release -> version.equals(release.version())).findFirst();
    }

    private static Map<String, String> shared(Platform platform) {
        var supported = RELEASES.get(platform).stream().filter(Release::supported).map(Release::values).toList();
        var result = new LinkedHashMap<>(supported.getFirst());
        supported.forEach(values -> result.entrySet().removeIf(entry -> !entry.getValue().equals(values.get(entry.getKey()))));
        return result;
    }

    // Each platform states all of its values, and nothing is looked up in another platform.
    // doc/components/settings/platforms.md records which release each value was verified on, and how.

    private static List<Release> debian() {
        var current = map(
                "service_manager", "systemd", "service_ctl", "systemctl", "ssh_unit", "ssh", "cron_unit", "cron",
                "time_unit", "systemd-timesyncd", "pkg", "apt-get", "pkg_install", "apt-get install",
                "pkg_refresh", "apt-get update", "admin_group", "sudo", "ca_dir", "/usr/local/share/ca-certificates",
                "ca_bundle", "/etc/ssl/certs/ca-certificates.crt", "ca_update", "update-ca-certificates");
        var withLogFiles = change(current, "auth_log", "/var/log/auth.log", "syslog", "/var/log/syslog");
        var sysvinit = change(withLogFiles, "service_manager", "sysvinit", "service_ctl", "service", "time_unit", null);
        return releases(
                old(sysvinit, "7"),
                old(withLogFiles, "8", "9", "10", "11"),
                supported(current, "12", "13"));
    }

    private static List<Release> ubuntu() {
        var timesyncd = map(
                "service_manager", "systemd", "service_ctl", "systemctl", "ssh_unit", "ssh", "cron_unit", "cron",
                "firewall_unit", "ufw", "time_unit", "systemd-timesyncd", "pkg", "apt-get",
                "pkg_install", "apt-get install", "pkg_refresh", "apt-get update", "admin_group", "sudo",
                "ca_dir", "/usr/local/share/ca-certificates", "ca_bundle", "/etc/ssl/certs/ca-certificates.crt",
                "ca_update", "update-ca-certificates", "auth_log", "/var/log/auth.log", "syslog", "/var/log/syslog");
        var chrony = change(timesyncd, "time_unit", "chrony");
        var upstart = change(timesyncd, "service_manager", "upstart", "service_ctl", "service", "time_unit", null);
        return releases(
                old(upstart, "14.04"),
                old(timesyncd, "16.04", "18.04", "20.04", "24.10", "25.04"),
                supported(timesyncd, "22.04", "24.04"),
                old(chrony, "25.10"),
                supported(chrony, "26.04", "26.10"));
    }

    private static List<Release> rhel() {
        var current = map(
                "service_manager", "systemd", "service_ctl", "systemctl", "ssh_unit", "sshd", "cron_unit", "crond",
                "firewall_unit", "firewalld", "time_unit", "chronyd", "pkg", "dnf", "pkg_install", "dnf install",
                "pkg_refresh", "dnf makecache", "admin_group", "wheel", "ca_dir", "/etc/pki/ca-trust/source/anchors",
                "ca_bundle", "/etc/pki/tls/certs/ca-bundle.crt", "ca_update", "update-ca-trust",
                "auth_log", "/var/log/secure", "syslog", "/var/log/messages");
        var yum = change(current, "pkg", "yum", "pkg_install", "yum install", "pkg_refresh", "yum makecache");
        // RHEL 6 does not grant wheel in sudoers, and update-ca-trust changes the bundle only after it is enabled.
        var upstart = change(yum, "service_manager", "upstart", "service_ctl", "service", "firewall_unit", "iptables",
                "time_unit", "ntpd", "admin_group", null, "ca_dir", null, "ca_update", null);
        return releases(
                old(upstart, "6"),
                old(yum, "7"),
                supported(current, "8", "9", "10"));
    }

    private static List<Release> fedora() {
        var current = map(
                "service_manager", "systemd", "service_ctl", "systemctl", "ssh_unit", "sshd", "cron_unit", "crond",
                "firewall_unit", "firewalld", "time_unit", "chronyd", "pkg", "dnf", "pkg_install", "dnf install",
                "pkg_refresh", "dnf makecache", "admin_group", "wheel", "ca_dir", "/etc/pki/ca-trust/source/anchors",
                "ca_bundle", "/etc/pki/ca-trust/extracted/pem/tls-ca-bundle.pem", "ca_update", "update-ca-trust");
        return releases(
                old(current, "40", "41", "42", "43"),
                supported(current, "44", "45"));
    }

    private static List<Release> suse() {
        var current = map(
                "service_manager", "systemd", "service_ctl", "systemctl", "ssh_unit", "sshd", "cron_unit", "cron",
                "firewall_unit", "firewalld", "time_unit", "chronyd", "pkg", "zypper", "pkg_install", "zypper install",
                "pkg_refresh", "zypper refresh", "ca_dir", "/etc/pki/trust/anchors",
                "ca_bundle", "/etc/ssl/ca-bundle.pem", "ca_update", "update-ca-certificates");
        var withLogFiles = change(current, "auth_log", "/var/log/messages", "syslog", "/var/log/messages");
        // SLES 11 and 12 have only what their documentation states.
        var twelve = change(current, "firewall_unit", "SuSEfirewall2", "time_unit", "ntp", "cron_unit", null,
                "ca_dir", null, "ca_bundle", null, "ca_update", null);
        var eleven = map("firewall_unit", "SuSEfirewall2", "time_unit", "ntp", "pkg", "zypper");
        return releases(
                old(eleven, "11"),
                old(twelve, "12"),
                supported(withLogFiles, "15"),
                supported(current, "16", "tumbleweed"));
    }

    private static List<Release> alpine() {
        var current = map(
                "service_manager", "openrc", "service_ctl", "rc-service", "ssh_unit", "sshd", "cron_unit", "crond",
                "pkg", "apk", "pkg_install", "apk add", "pkg_refresh", "apk update",
                "ca_dir", "/usr/local/share/ca-certificates", "ca_bundle", "/etc/ssl/certs/ca-certificates.crt",
                "ca_update", "update-ca-certificates", "auth_log", "/var/log/messages", "syslog", "/var/log/messages");
        return releases(
                old(current, "3.17", "3.18", "3.19", "3.20", "3.21"),
                supported(current, "3.22", "3.23", "3.24", "3.25"));
    }

    private static List<Release> arch() {
        var current = map(
                "service_manager", "systemd", "service_ctl", "systemctl", "ssh_unit", "sshd", "cron_unit", "cronie",
                "time_unit", "systemd-timesyncd", "pkg", "pacman", "pkg_install", "pacman -S",
                "ca_dir", "/etc/ca-certificates/trust-source/anchors",
                "ca_bundle", "/etc/ssl/certs/ca-certificates.crt", "ca_update", "update-ca-trust");
        return List.of(new Release(null, true, current));
    }

    private static Map<String, String> map(String... pairs) {
        return change(Map.of(), pairs);
    }

    /** Returns a copy with the given name and value pairs applied, where a null value removes the name. */
    private static Map<String, String> change(Map<String, String> base, String... pairs) {
        var result = new LinkedHashMap<>(base);
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i + 1] == null) result.remove(pairs[i]);
            else result.put(pairs[i], pairs[i + 1]);
        }
        return result;
    }

    private static List<Release> old(Map<String, String> values, String... versions) {
        return releases(values, false, versions);
    }

    private static List<Release> supported(Map<String, String> values, String... versions) {
        return releases(values, true, versions);
    }

    private static List<Release> releases(Map<String, String> values, boolean supported, String... versions) {
        return java.util.Arrays.stream(versions).map(version -> new Release(version, supported, values)).toList();
    }

    @SafeVarargs
    private static List<Release> releases(List<Release>... groups) {
        return java.util.Arrays.stream(groups).flatMap(List::stream).toList();
    }
}
