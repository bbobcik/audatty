package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.PlatformCatalog.Platform;
import cz.auderis.audatty.settings.PlatformCatalog.VersionState;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformCatalogTest {
    private static final String UNSET = "UNSET";

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            # platform, version,    variable,         value
            rhel,       NONE,       service_manager,  systemd
            rhel,       NONE,       pkg,              dnf
            rhel,       6,          service_manager,  upstart
            rhel,       6,          service_ctl,      service
            rhel,       6,          pkg_install,      yum install
            rhel,       6,          firewall_unit,    iptables
            rhel,       7,          pkg_refresh,      yum makecache
            rhel,       7,          service_manager,  systemd
            debian,     NONE,       auth_log,         UNSET
            debian,     NONE,       ssh_unit,         ssh
            debian,     NONE,       time_unit,        systemd-timesyncd
            debian,     11,         auth_log,         /var/log/auth.log
            debian,     12,         syslog,           UNSET
            debian,     7,          service_manager,  sysvinit
            debian,     7,          time_unit,        UNSET
            ubuntu,     NONE,       time_unit,        UNSET
            ubuntu,     NONE,       auth_log,         /var/log/auth.log
            ubuntu,     24.04,      time_unit,        systemd-timesyncd
            ubuntu,     26.04,      time_unit,        chrony
            ubuntu,     14.04,      service_manager,  upstart
            ubuntu,     NONE,       firewall_unit,    ufw
            fedora,     NONE,       auth_log,         UNSET
            suse,       NONE,       auth_log,         UNSET
            suse,       NONE,       admin_group,      UNSET
            suse,       NONE,       firewall_unit,    firewalld
            suse,       15,         syslog,           /var/log/messages
            suse,       12,         firewall_unit,    SuSEfirewall2
            suse,       11,         ca_bundle,        UNSET
            suse,       11,         time_unit,        ntp
            suse,       tumbleweed, auth_log,         UNSET
            alpine,     NONE,       service_ctl,      rc-service
            rhel,       6,          admin_group,      UNSET
            rhel,       6,          ca_dir,           UNSET
            rhel,       6,          ca_update,        UNSET
            rhel,       6,          ca_bundle,        /etc/pki/tls/certs/ca-bundle.crt
            rhel,       7,          admin_group,      wheel
            suse,       12,         service_manager,  systemd
            suse,       12,         time_unit,        ntp
            suse,       12,         cron_unit,        UNSET
            suse,       12,         ca_bundle,        UNSET
            suse,       12,         syslog,           UNSET
            suse,       11,         service_manager,  UNSET
            suse,       11,         pkg_install,      UNSET
            suse,       11,         pkg,              zypper
            alpine,     3.20,       pkg_install,      apk add
            arch,       NONE,       cron_unit,        cronie
            arch,       NONE,       pkg_refresh,      UNSET
            arch,       NONE,       admin_group,      UNSET
            alpine,     NONE,       admin_group,      UNSET
            alpine,     3.20,       admin_group,      UNSET
            rhel,       9,          admin_group,      wheel
            rhel,       9,          ca_bundle,        /etc/pki/tls/certs/ca-bundle.crt
            fedora,     45,         ca_bundle,        /etc/pki/ca-trust/extracted/pem/tls-ca-bundle.pem
            fedora,     NONE,       ca_bundle,        /etc/pki/ca-trust/extracted/pem/tls-ca-bundle.pem
            """)
    void suppliesTheValuesOfAReleaseOrThoseThatSupportedReleasesShare(String id, String version, String variable,
                                                                      String value) {
        var values = PlatformCatalog.values(new TagPlatform(id, version));

        assertThat(values.getOrDefault("platform_" + variable, UNSET)).isEqualTo(value);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            # platform, version,    family,  state
            debian,     12,         debian,  KNOWN
            ubuntu,     24.04,      debian,  KNOWN
            fedora,     44,         rhel,    KNOWN
            suse,       tumbleweed, suse,    KNOWN
            rhel,       NONE,       rhel,    MISSING
            rhel,       '',         rhel,    MISSING
            debian,     99,         debian,  UNKNOWN
            alpine,     3.25,       alpine,  KNOWN
            alpine,     9.9,        alpine,  UNKNOWN
            """)
    void identifiesThePlatformAndStatesItsVersion(String id, String version, String family, VersionState state) {
        var platform = new TagPlatform(id, version);

        assertThat(PlatformCatalog.recognizes(platform)).isTrue();
        assertThat(PlatformCatalog.versionState(platform)).isEqualTo(state);
        assertThat(PlatformCatalog.values(platform))
                .containsEntry("platform_id", id)
                .containsEntry("platform_family", family);
        assertThat(PlatformCatalog.values(platform).get("platform_version"))
                .isEqualTo(state == VersionState.MISSING ? null : version);
    }

    @ParameterizedTest
    @CsvSource({"debian,99", "rhel,99", "suse,99", "ubuntu,99.04"})
    void treatsAReleaseOutsideTheCatalogLikeAMissingVersion(String id, String version) {
        var values = new HashMap<>(PlatformCatalog.values(new TagPlatform(id, version)));

        values.remove("platform_version");

        assertThat(values).isEqualTo(PlatformCatalog.values(new TagPlatform(id, null)));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            # platform,  version
            gentoo,      NONE
            DEBIAN,      12
            '',          12
            NONE,        12
            debian,      12.5
            debian,      bookworm
            debian,      ' 12'
            ubuntu,      24
            alpine,      3
            rhel,        tumbleweed
            arch,        1
            """)
    void suppliesNothingForAnUnknownPlatformOrMalformedVersion(String id, String version) {
        var platform = new TagPlatform(id, version);

        assertThat(PlatformCatalog.recognizes(platform)).isFalse();
        assertThat(PlatformCatalog.values(platform)).isEmpty();
        assertThat(PlatformCatalog.label(platform)).isEqualTo("Unrecognized platform");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            # platform, version, label
            debian,     12,      Debian 12
            ubuntu,     24.04,   Ubuntu 24.04
            rhel,       9,       RHEL family 9
            fedora,     NONE,    Fedora
            suse,       15,      SUSE 15
            alpine,     3.20,    Alpine 3.20
            arch,       NONE,    Arch
            """)
    void labelsAPlatform(String id, String version, String label) {
        assertThat(PlatformCatalog.label(new TagPlatform(id, version))).isEqualTo(label);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            # ID in os-release,     VERSION_ID,  platform, tag version
            debian,                 12,          debian,   12
            debian,                 NONE,        debian,   NONE
            ubuntu,                 24.04,       ubuntu,   24.04
            ubuntu,                 24,          ubuntu,   NONE
            rhel,                   8.10,        rhel,     8
            centos,                 7,           rhel,     7
            rocky,                  9.4,         rhel,     9
            almalinux,              10.0,        rhel,     10
            ol,                     9.4,         rhel,     9
            fedora,                 44,          fedora,   44
            sles,                   15.6,        suse,     15
            opensuse-leap,          16.0,        suse,     16
            opensuse-tumbleweed,    20261221,    suse,     tumbleweed
            alpine,                 3.20.3,      alpine,   3.20
            alpine,                 3.21_alpha1, alpine,   NONE
            arch,                   20261220,    arch,     NONE
            linuxmint,              22,          NONE,     NONE
            amzn,                   2023,        NONE,     NONE
            """)
    void mapsAReleaseToThePlatformThatTagsUse(String id, String versionId, String platform, String version) {
        var expected = platform == null ? Optional.<TagPlatform>empty() : Optional.of(new TagPlatform(platform, version));

        assertThat(PlatformCatalog.fromRelease(id, versionId == null ? "" : versionId)).isEqualTo(expected);
    }

    @ParameterizedTest
    @MethodSource("releases")
    void keepsEveryValueSafeToInsert(TagPlatform release) {
        var values = PlatformCatalog.values(release);

        assertThat(values).containsKey("platform_pkg");
        assertThat(ScopedSnippetVariables.validate(values)).isEqualTo(values);
        values.forEach((name, value) -> {
            assertThat(name).startsWith("platform_");
            assertThat(value).as(release + " " + name).matches(
                    name.equals("platform_pkg_install") || name.equals("platform_pkg_refresh")
                            ? "[A-Za-z0-9-]+( [A-Za-z0-9-]+)*" : "[A-Za-z0-9._/-]+");
        });
    }

    @Test
    void listsAReleaseOfEveryPlatform() {
        assertThat(releases()).extracting(TagPlatform::id)
                .containsOnly(Arrays.stream(Platform.values()).map(Platform::id).toArray(String[]::new));
    }

    static List<TagPlatform> releases() {
        return PlatformCatalog.releases();
    }
}
