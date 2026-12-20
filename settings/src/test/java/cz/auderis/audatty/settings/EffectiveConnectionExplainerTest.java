package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Layer;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Ownership;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EffectiveConnectionExplainerTest {

    @TempDir
    Path temp;

    @Test
    void keepsExplicitEqualValueAndFontResetOrigins() throws Exception {
        var settings = new SettingsJsonMapper().objectMapper().readValue("""
                {"applicationName":"Audatty","lastPort":22,"scrollbackSize":900,"rootGroup":{"id":"root","name":"Root",
                  "terminalPreferences":{"fontFamily":"Monospaced","fontFace":"Bold","fontSize":16},
                  "servers":[{"id":"server","name":"Server","host":"fixture.test","port":22,
                    "username":"user","terminalPreferences":{"fontFamily":"Dialog","fontSize":16}}]}}
                """, ApplicationSettings.class);
        var ancestors = List.of(settings.rootGroup());
        var profile = settings.rootGroup().servers().getFirst();
        var effective = EffectiveConnectionSettings.resolve(settings, ancestors, profile);
        var explanation = EffectiveConnectionExplainer.explain(settings, ancestors, profile,
                "internal", null, false, List.of());
        assertThat(EffectiveConnectionSettings.resolveAncestors(settings, ancestors).terminalPreferences().fontFace()).isEqualTo("Bold");
        assertThat(effective.terminalPreferences().fontSize()).isEqualTo(16);
        assertThat(entry(explanation, "terminal.font.size").origin().layer()).isEqualTo(Layer.PROFILE);
        assertThat(entry(explanation, "terminal.font.face").origin().layer()).isEqualTo(Layer.PROFILE);
        assertThat(entry(explanation, "terminal.font.face").value()).isEqualTo("Regular");
    }

    @ParameterizedTest
    @CsvSource({
            "true, PROFILE, 18",
            "false, GROUP, 16"
    })
    void explainsLegacyAndCurrentSettingsUsingTheSameLaunchPrecedence(boolean profileOverride, Layer layer, int expected) throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var localTerminal = profileOverride ? "{\"fontSize\":18}" : "{}";
        var legacyJson = """
                {"applicationName":"Audatty","lastPort":22,"scrollbackSize":900,
                 "rootGroup":{"id":"root","name":"Root","terminalPreferences":{"fontSize":15},
                   "groups":[{"id":"parent","name":"Parent","terminalPreferences":{"fontSize":16},
                     "authenticationSettings":{"authentication":"PUBLIC_KEY","privateKeyFile":"hidden-fixture-key-path"},
                     "servers":[{"id":"server","name":"Duplicate alias","host":"fixture.test","port":2201,
                       "username":"fixture-user","startupCommand":"hidden-fixture-startup","terminalPreferences":%s}]}]}}
                """.formatted(localTerminal);
        var legacy = mapper.readValue(legacyJson, ApplicationSettings.class);
        String currentJson = mapper.writeValueAsString(legacy);
        var current = mapper.readValue(currentJson, ApplicationSettings.class);
        var currentTree = mapper.readTree(currentJson);
        assertThat(currentTree.has("configurationTree")).isTrue();
        assertThat(currentTree.has("rootGroup")).isFalse();
        var before = resolve(legacy);
        assertThat(resolve(current)).isEqualTo(before);

        var explanation = explain(legacy);
        assertThat(explain(current)).isEqualTo(explanation);
        assertThat(before.terminalPreferences().fontSize()).isEqualTo(expected);
        assertThat(entry(explanation, "terminal.font.size")).satisfies(entry -> {
            assertThat(entry.value()).isEqualTo(Integer.toString(expected));
            assertThat(entry.origin().layer()).isEqualTo(layer);
            assertThat(entry.origin().targetId()).isEqualTo(profileOverride ? "server" : "parent");
        });
        assertThat(entry(explanation, "terminal.scrollback.size").value()).isEqualTo("1000");
        assertThat(entry(explanation, "ssh.auth.method").value()).isEqualTo("public key");
        assertThat(entry(explanation, "ssh.auth.privateKeyFile").origin().targetId()).isEqualTo("parent");
        assertThat(entry(explanation, "ssh.startupCommand").value()).contains("launch leaves it unused");
        assertThat(entry(explanation, "ssh.keepalive").usesDefaultKeepalive()).isTrue();
        assertThat(entry(explanation, "ssh.keepalive").origin().label()).isEqualTo("Audatty default");
        assertThat(explanation.toString()).doesNotContain("hidden-fixture-key-path", "hidden-fixture-startup");
        assertThatThrownBy(explanation.entries()::clear).isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest
    @CsvSource({"2202, 2202, IMPORT", "90000, 22, DEFAULT", "broken, 22, DEFAULT"})
    void explainsImportedLaunchAndOverlayWithUnsupportedDirectiveNamesOnly(String port, int expected, Layer portOrigin) {
        var config = """
                Include /hidden/include
                Host *
                  Compression yes
                Host fixture
                  HostName actual.fixture.test
                  User fixture-user
                  Port %s
                  IdentityFile /hidden/key
                  ProxyCommand=hidden-proxy-argument
                """.formatted(port);
        var parsed = SshConfigParser.inspect(config);
        assertThat(parsed.hosts()).isEqualTo(SshConfigParser.parse(config));
        var host = parsed.hosts().getFirst();
        var overlay = new VirtualServerOverlay("ssh-config", "fixture", "Overlay title",
                new InheritableTerminalPreferences("Fixture font", null, null, null, null, null, null, null, null, null),
                true, McpAccessPreset.READ_ONLY, null, null, List.of());
        var profile = host.toProfile(overlay);
        var defaults = ApplicationSettings.defaults();
        var explanation = EffectiveConnectionExplainer.explain(defaults, List.of(), profile, "ssh-config",
                host, true, parsed.outOfScope());
        assertThat(profile.port()).isEqualTo(expected);
        assertThat(entry(explanation, "ssh.port").origin().layer()).isEqualTo(portOrigin);
        assertThat(entry(explanation, "ssh.host").value()).isEqualTo(profile.host());
        assertThat(entry(explanation, "ssh.host").origin().ownership()).isEqualTo(Ownership.EXTERNAL_READ_ONLY);
        assertThat(entry(explanation, "terminal.font.family").value())
                .isEqualTo(EffectiveConnectionSettings.resolve(defaults, List.of(), profile).terminalPreferences().fontFamily());
        assertThat(entry(explanation, "terminal.font.family").origin().layer()).isEqualTo(Layer.OVERLAY);
        assertThat(explanation.unsupportedDirectives()).anySatisfy(directive -> {
            assertThat(directive.name()).isEqualTo("ProxyCommand");
            assertThat(directive.reason()).isEqualTo(Reason.UNSUPPORTED);
        });
        assertThat(explanation.unsupportedDirectives()).extracting("name").contains("Include", "Compression");
        assertThat(explanation.profile()).isNotEqualTo(new EffectiveConnectionExplanation.ProfileIdentity("internal", profile.id()));
        assertThat(explanation.toString()).doesNotContain("/hidden", "hidden-proxy-argument");
    }

    @Test
    void missingSourceHasNoCachedProfilesAndAnUnreadableSourceReportsFailure() throws Exception {
        Path absent = temp.resolve("missing-config");
        var source = new SshConfigVirtualSource(absent);
        assertThat(source.inspect().present()).isFalse();
        assertThat(source.load()).isEmpty();
        Path notFile = Files.createDirectory(temp.resolve("not-file"));
        assertThatIOException().isThrownBy(() -> new SshConfigVirtualSource(notFile).inspect());
    }

    private static EffectiveConnectionSettings resolve(ApplicationSettings settings) {
        var groups = ancestors(settings);
        return EffectiveConnectionSettings.resolve(settings, groups, groups.getLast().servers().getFirst());
    }

    private static EffectiveConnectionExplanation explain(ApplicationSettings settings) {
        var groups = ancestors(settings);
        return EffectiveConnectionExplainer.explain(settings, groups, groups.getLast().servers().getFirst(),
                "internal", null, false, List.of());
    }

    private static List<ConnectionGroup> ancestors(ApplicationSettings settings) {
        return List.of(settings.rootGroup(), settings.rootGroup().groups().getFirst());
    }

    private static EffectiveConnectionExplanation.Entry entry(EffectiveConnectionExplanation explanation, String id) {
        return explanation.entries().stream().filter(entry -> entry.id().equals(id)).findFirst().orElseThrow();
    }
}
