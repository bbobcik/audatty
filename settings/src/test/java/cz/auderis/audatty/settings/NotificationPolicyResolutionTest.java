package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationPolicyResolutionTest {
    enum Scope { APPLICATION, TAG, GROUP, CONNECTION }

    @ParameterizedTest
    @EnumSource(Scope.class)
    void usesConnectionThenGroupThenRankedTagsThenApplication(Scope mostSpecific) {
        String source = "internal";
        var profileId = new EffectiveConnectionExplanation.ProfileIdentity(source, "gateway");
        var tags = new OrganizationSettings(
                List.of(new TagDefinition("a-parent", "Parent", null, policy(45), null),
                        new TagDefinition("z-direct", "Direct", null, policy(50), null)),
                mostSpecific == Scope.APPLICATION ? List.of() : List.of(new OrganizationSettings.ProfileMembership(profileId, "z-direct")),
                List.of()).withViews(new ViewOrganization(List.of(), java.util.Set.of(),
                        java.util.Map.of("z-direct", "a-parent"), List.of()));
        var app = ApplicationSettings.defaults();
        app = app.withConfigurationTree(app.configurationTree().withOrganization(tags));
        boolean groupOverrides = mostSpecific == Scope.GROUP || mostSpecific == Scope.CONNECTION;
        var group = new ConnectionGroup("prod", "Production", InheritableTerminalPreferences.empty()
                .withNotifications(groupOverrides ? policy(60) : null), List.of(), List.of());
        var profile = new SavedServerProfile("gateway", "Gateway", "gateway.example.test", 22, "operator",
                SavedServerAuthentication.PUBLIC_KEY, "", "", InheritableTerminalPreferences.empty()
                .withNotifications(mostSpecific == Scope.CONNECTION ? policy(70) : null));
        assertThat(EffectiveConnectionSettings.resolve(app, List.of(group), profile, profileId).notifications().silenceSeconds())
                .isEqualTo(switch (mostSpecific) {
                    case APPLICATION -> 30;
                    case TAG -> 50;
                    case GROUP -> 60;
                    case CONNECTION -> 70;
                });
    }

    private static SessionAttentionSettings policy(int seconds) {
        return new SessionAttentionSettings(null, null, seconds, 15, true, true, false);
    }
}
