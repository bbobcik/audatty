package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides settings json mapper test behavior for persisted settings code.
 */

class SettingsJsonMapperTest {
    @Test
    void migratesLegacyNotificationSoundAndRoundTripsACustomCue() throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var legacy = mapper.readValue("""
                {"trigger":"EITHER","activity":"CONTENT","silenceSeconds":30,"acknowledgementSeconds":15,
                 "flash":true,"icon":true,"sound":true}
                """, SessionAttentionSettings.class);
        assertThat(legacy.soundCue()).isEqualTo(SessionAttentionSettings.SoundCue.DEFAULT);
        assertThat(mapper.readValue("{\"backgroundSound\":true}", ShellTimeoutSettings.class).warningSound())
                .isEqualTo(SessionAttentionSettings.SoundCue.DEFAULT);
        var custom = new SessionAttentionSettings(legacy.trigger(), legacy.activity(), 30, 15, true, true,
                new SessionAttentionSettings.SoundCue(SessionAttentionSettings.SoundMode.CUSTOM, "C:/Sounds/alert.wav"));
        var tag = new TagDefinition("production", "Production", null, custom, new TagPlatform("rhel", "9"));
        var root = new ConnectionGroup("root", "Root", InheritableTerminalPreferences.empty().withNotifications(custom),
                java.util.List.of(), java.util.List.of());
        var tree = ConfigurationTree.fromLegacyRoot(root).withOrganization(OrganizationSettings.empty().withTag(tag));
        assertThat(mapper.readValue(mapper.writeValueAsBytes(tree), ConfigurationTree.class)).isEqualTo(tree);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', nullValues = "NONE", textBlock = """
            # stored platform;                  id;      version
            {"id":"debian","version":"12"};     debian;  12
            {"id":"arch"};                      arch;    NONE
            {"id":"gentoo","version":"2.15"};   gentoo;  2.15
            {"id":"debian","version":"a b"};    debian;  a b
            {"id":"  ","version":""};           '  ';    ''
            {"version":"9"};                    NONE;    9
            {"id":"rhel","future":true};        rhel;    NONE
            """)
    void loadsAndKeepsATagPlatformAsStored(String stored, String id, String version) throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var tag = mapper.readValue("{\"id\":\"tag\",\"label\":\"Servers\",\"platform\":" + stored + "}",
                TagDefinition.class);

        assertThat(tag.platform()).isEqualTo(new TagPlatform(id, version));
        assertThat(mapper.readValue(mapper.writeValueAsString(tag), TagDefinition.class)).isEqualTo(tag);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"id\":\"tag\",\"label\":\"Servers\"}",
            "{\"id\":\"tag\",\"label\":\"Servers\",\"platform\":null}"})
    void loadsATagWithoutAPlatform(String stored) throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();

        assertThat(mapper.readValue(stored, TagDefinition.class).platform()).isNull();
    }

    @Test
    void persistsNotificationDefaultsWithoutDiscardingOtherSystemPreferences() throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var old = mapper.readValue("{\"gestureIntervalMillis\":350}", SystemPreferences.class);
        assertThat(old.sessionAttention()).isEqualTo(SessionAttentionSettings.DEFAULTS);
        var chosen = new SessionAttentionSettings(SessionAttentionSettings.Trigger.OSC,
                SessionAttentionSettings.Activity.NEW_LINES, 60, 7, false, true, true);
        var result = mapper.readValue(mapper.writeValueAsString(old.withSessionAttention(chosen)), SystemPreferences.class);
        assertThat(result.sessionAttention()).isEqualTo(chosen);
        assertThat(result.gestureIntervalMillis()).isEqualTo(350);
    }

    @Test
    void defaultsAndPreservesSystemPreferencesAcrossUnrelatedSettingsChanges() throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var settings = mapper.readValue("""
                {"applicationName":"Audatty","lastPort":22}
                """, ApplicationSettings.class);
        assertThat(settings.systemPreferences()).isEqualTo(SystemPreferences.defaults());

        var preferences = new SystemPreferences(SystemPreferences.WakePolicy.IF_IP_UNCHANGED,
                new CommandHistorySettings(new CommandHistorySettings.ExitHighlight("7, 11-13", "#1A4E80"), null));
        var changed = settings.withSystemPreferences(preferences)
                .withInputSequences(List.of(new InputSequence("probe", "Check", "true")))
                .withUiLayoutSettings(UiLayoutSettings.defaults());
        var readBack = mapper.readValue(mapper.writeValueAsString(changed), ApplicationSettings.class);

        assertThat(readBack.systemPreferences()).isEqualTo(preferences);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        """
        {"applicationName":"Audatty","lastPort":22,"rootGroup":{"id":"root","name":"Connections"}}
        """,
        """
        {"applicationName":"Audatty","lastPort":22,
         "configurationTree":{"version":2,"virtualServerOverlays":[{"sourceId":"ssh-config","serverKey":"ExactAlias"}]}}
        """
    })
    void loadsOrganizationAdditivelyAndPreservesItDuringOtherSettingsEdits(String json) throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var loaded = mapper.readValue(json, ApplicationSettings.class);
        var tree = loaded.configurationTree();
        assertThat(tree.organization()).isEqualTo(OrganizationSettings.empty());

        var profile = new ProfileIdentity("ssh-config", "ExactAlias");
        var group = new GroupIdentity("ssh-config", "imported-root");
        var organization = tree.organization().withTag(new TagDefinition("tag", "Release", "green"))
                .editMemberships("tag", Set.of(profile), Set.of(group), true, profile::equals, group::equals);
        var updated = loaded.withConfigurationTree(tree.withOrganization(organization)
                .withInternalRoot(tree.internalRootGroup()).withVirtualServerOverlays(tree.virtualServerOverlays()))
                .withInputSequences(List.of(new InputSequence("seq", "List", "ls")));

        var restored = mapper.readValue(mapper.writeValueAsString(updated), ApplicationSettings.class);

        assertThat(restored).isEqualTo(updated);
        assertThat(restored.configurationTree().virtualServerOverlays()).isEqualTo(tree.virtualServerOverlays());
        assertThat(restored.configurationTree().organization()).isEqualTo(organization);
    }


    /**
     * Coordinates the should round trip application settings helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRoundTripApplicationSettings() throws Exception {
        // Given
        ObjectMapper mapper = new SettingsJsonMapper().objectMapper();
        ApplicationSettings settings = ApplicationSettings.defaults()
                                                          .withInputSequences(List.of(new InputSequence("seq-1", "List files", "ls -la\n")));
        SavedServerProfile profile = new SavedServerProfile(
                "server-1",
                "Prod",
                "prod.example.test",
                22,
                "ops",
                SavedServerAuthentication.PUBLIC_KEY,
                "id_ed25519",
                "",
                "Incident Bridge",
                InheritableTerminalPreferences.empty(),
                McpAccessPreset.CONTROL_AND_PROBES,
                new AntiIdleSettings(true, 60, " \b"),
                new SshKeepaliveSettings(true, 30),
                List.of(new PortForwardingRule(
                        "forward-1",
                        "web",
                        PortForwardingKind.LOCAL,
                        true,
                        "127.0.0.1",
                        8080,
                        "target.example.test",
                        80,
                        PortForwardingRule.StartupFailurePolicy.REUSE_EXISTING)));
        settings = new ApplicationSettings(
                settings.applicationName(),
                settings.lastHost(),
                settings.lastPort(),
                settings.lastUsername(),
                settings.lastPrivateKeyFile(),
                settings.scrollbackSize(),
                settings.terminalPreferences(),
                null,
                new ConnectionGroup(
                        "root",
                        "Connections",
                        InheritableTerminalPreferences.empty(),
                        InheritableAuthenticationSettings.empty(),
                        List.of(),
                        List.of(profile)),
                settings.mcpSettings(),
                settings.inputSequences(),
                settings.presentationSettings(),
                List.of(new SensitiveTextEntry("secret-1", "Root password")),
                new UiLayoutSettings(1280, 800, 340, true, List.of("application", "group:internal:root"), "server:internal:server-1"));

        // When
        String json = mapper.writeValueAsString(settings);
        ApplicationSettings restored = mapper.readValue(json, ApplicationSettings.class);

        // Then
        assertThat(restored).isEqualTo(settings);
    }

    @Test
    void shouldKeepWarningBehaviorForSavedRulesWithoutAStartupPolicy() throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var rule = mapper.readValue("""
                {"id":"rule-1","name":"SOCKS","kind":"DYNAMIC","enabled":true,"bindHost":"127.0.0.1","bindPort":1080}
                """, PortForwardingRule.class);
        assertThat(rule.startupFailurePolicy()).isEqualTo(PortForwardingRule.StartupFailurePolicy.CONTINUE_WITH_WARNING);
    }

    /**
     * Verifies that old settings files without GUI layout state still load.
     */
    @Test
    void shouldDefaultMissingUiLayoutSettings() throws Exception {
        // Given
        ObjectMapper mapper = new SettingsJsonMapper().objectMapper();
        String json = """
                {
                  "applicationName": "Audatty",
                  "lastHost": "",
                  "lastPort": 22,
                  "lastUsername": "",
                  "lastPrivateKeyFile": "",
                  "scrollbackSize": 1000
                }
                """;

        // When
        ApplicationSettings restored = mapper.readValue(json, ApplicationSettings.class);

        // Then
        assertThat(restored.uiLayoutSettings()).isEqualTo(UiLayoutSettings.defaults());
    }
}
