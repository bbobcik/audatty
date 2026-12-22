package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.PlatformChoice;
import cz.auderis.audatty.settings.ScopedInputSequences;
import cz.auderis.audatty.settings.ScopedSnippetVariables.Effective;
import cz.auderis.audatty.settings.SessionAttentionSettings;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.TagPlatform;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformDetectionTest {
    private static final ProfileIdentity PROFILE = new ProfileIdentity("internal", "gateway");
    private static final GroupIdentity GROUP = new GroupIdentity("internal", "root");

    /**
     * A tag reads {@code label:platform:version:place}; the place is {@code direct}, {@code group} or nothing.
     * Every offered change must leave the connection with the detected platform.
     */
    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            # tags,                                        release;       offer;   candidates; replaced
            web:debian:12:direct;                          debian 12;     MATCHES; ;           ;
            web:debian:12:group;                           debian 12;     MATCHES; ;           ;
            srv:rhel:9:;                                   rocky 9.4;     ASSIGN;  srv;        ;
            '';                                            rocky 9.4;     ASSIGN;  ;           ;
            old:debian:11:direct;                          debian 12;     ASSIGN;  ;           old
            old:debian:11:group;                           debian 12;     ASSIGN;  ;           ;
            old:debian:11:direct other:rhel:9:direct;      debian 12;     ASSIGN;  ;           old,other
            a:debian:12:direct b:debian:11:direct;         debian 12;     ASSIGN;  a;          b
            web:debian:12: old:debian::direct;             debian 12;     ASSIGN;  web;        old
            Debian-12:::;                                  debian 12;     BIND;    Debian-12;  ;
            Debian-12::: old:alpine:3.20:direct;           debian 12;     BIND;    Debian-12;  old
            x:windows:1:direct;                            arch;          ASSIGN;  ;           x
            """)
    void offersAChangeThatGivesTheConnectionTheDetectedPlatform(String tags, String release, String kind,
                                                               String candidates, String replaced) {
        var organization = organization(tags);
        var current = organization.platform(PROFILE, List.of(GROUP));

        var offer = PlatformDetection.offer(release, current, organization, PROFILE);

        TagDefinition chosen = null;
        List<TagDefinition> removed = List.of();
        TagPlatform detected = switch (offer) {
            case PlatformDetection.Offer.Matches matches -> {
                assertThat(kind).isEqualTo("MATCHES");
                yield matches.platform();
            }
            case PlatformDetection.Offer.Assign assign -> {
                assertThat(kind).isEqualTo("ASSIGN");
                assertThat(labels(assign.candidates())).isEqualTo(names(candidates));
                chosen = assign.candidates().isEmpty()
                        ? PlatformDetection.newTag(assign.platform(), organization) : assign.candidates().getFirst();
                removed = assign.replaced();
                yield assign.platform();
            }
            case PlatformDetection.Offer.Bind bind -> {
                assertThat(kind).isEqualTo("BIND");
                assertThat(List.of(bind.tag().label())).isEqualTo(names(candidates.replace('-', ' ')));
                chosen = bind.tag().withPlatform(bind.platform());
                removed = bind.replaced();
                yield bind.platform();
            }
            case PlatformDetection.Offer.Manual manual -> throw new AssertionError(manual.reason());
        };
        assertThat(labels(removed)).isEqualTo(names(replaced));
        if (chosen != null) {
            var updated = PlatformDetection.apply(chosen, removed, organization, PROFILE);

            var result = updated.platform(PROFILE, List.of(GROUP));
            assertThat(result.status()).isEqualTo(PlatformChoice.Status.RESOLVED);
            assertThat(result.platform()).isEqualTo(detected);
        }
    }

    @ParameterizedTest
    @CsvSource({"linuxmint 22, PLATFORM_NOT_SUPPORTED", "'', PLATFORM_DETECTION_FAILED"})
    void leavesTheChoiceToTheOperator(String release, String reason) {
        var offer = PlatformDetection.offer(release, PlatformChoice.none(), OrganizationSettings.empty(), PROFILE);

        assertThat(offer).isEqualTo(new PlatformDetection.Offer.Manual(reason));
    }

    @ParameterizedTest
    @CsvSource({"'', Debian 12", "Debian 12, Debian 12 2", "debian 12;Debian 12 2, Debian 12 3"})
    void namesANewTagWithoutRepeatingALabel(String existing, String expected) {
        var tags = new ArrayList<TagDefinition>();
        for (var label : existing.split(";")) {
            if (!label.isEmpty()) tags.add(new TagDefinition(label, label, null));
        }
        var organization = new OrganizationSettings(tags, List.of(), List.of());

        var tag = PlatformDetection.newTag(new TagPlatform("debian", "12"), organization);

        assertThat(tag.label()).isEqualTo(expected);
        assertThat(tag.platform()).isEqualTo(new TagPlatform("debian", "12"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            NOTHING;       ''
            SEQUENCES;     input sequences: Restart
            VARIABLES;     variables: a, b
            NOTIFICATIONS; notification settings
            """)
    void namesWhatAReplacedTagSupplies(String supplies, String expected) {
        var tag = new TagDefinition("old", "old", null);
        var tree = cz.auderis.audatty.settings.ApplicationSettings.defaults().configurationTree();
        var scope = ScopedInputSequences.Scope.tag("old");
        switch (supplies) {
            case "SEQUENCES" -> tree = tree.withInputSequenceCatalog(tree.inputSequenceCatalog()
                    .with(scope, List.of(ScopedInputSequences.Entry.normal("s", "Restart", "true"))));
            case "VARIABLES" -> tree = tree.withSnippetVariables(tree.snippetVariables()
                    .with(scope, Map.of("b", "2", "a", "1")));
            case "NOTIFICATIONS" -> tag = tag.withNotifications(SessionAttentionSettings.DEFAULTS);
            default -> { }
        }

        assertThat(String.join("; ", PlatformDetection.losses(tag, tree))).isEqualTo(expected);
    }

    private static OrganizationSettings organization(String spec) {
        var organization = OrganizationSettings.empty();
        for (var word : spec.split(" ")) {
            if (word.isEmpty()) continue;
            var parts = word.split(":", -1);
            var platform = parts[1].isEmpty() ? null : new TagPlatform(parts[1], parts[2].isEmpty() ? null : parts[2]);
            organization = organization.withTag(new TagDefinition(parts[0], parts[0].replace('-', ' '), null, null, platform));
            if (parts[3].equals("direct")) {
                organization = organization.editMemberships(parts[0], java.util.Set.of(PROFILE), java.util.Set.of(),
                        true, ignored -> true, ignored -> true);
            } else if (parts[3].equals("group")) {
                organization = organization.editMemberships(parts[0], java.util.Set.of(), java.util.Set.of(GROUP),
                        true, ignored -> true, ignored -> true);
            }
        }
        return organization;
    }

    private static List<String> labels(List<TagDefinition> tags) {
        return tags.stream().map(TagDefinition::label).sorted().toList();
    }

    private static List<String> names(String list) {
        return list == null || list.isBlank() ? List.of() : Arrays.stream(list.split(",")).sorted().toList();
    }
}
