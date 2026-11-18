package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Optional;

import static cz.auderis.audatty.settings.DisplayAppearanceProfile.Scope;
import static org.assertj.core.api.Assertions.assertThat;

class DisplayAppearanceResolverTest {
    private static final DisplayAppearanceProfile.DisplayId EXTERNAL = new DisplayAppearanceProfile.DisplayId("external");
    private static final Scope APPLICATION = Scope.application();
    private static final Scope ROOT = Scope.group(new GroupIdentity("internal", "root"));
    private static final Scope GROUP = Scope.group(new GroupIdentity("internal", "project"));
    private static final Scope CONNECTION = Scope.connection(new EffectiveConnectionExplanation.ProfileIdentity("internal", "server"));

    @ParameterizedTest
    @CsvSource({"false,false,22", "true,false,16", "true,true,24"})
    void usesScopeFirst(boolean regularOverride, boolean displayOverride, int expectedSize) {
        var tree = ConfigurationTree.defaults().withDisplayAppearanceProfiles(APPLICATION, List.of(row(22, true, null)));
        if (displayOverride) tree = tree.withDisplayAppearanceProfiles(CONNECTION, List.of(row(24, false, null)));
        var layers = List.of(layer(ROOT, null), layer(GROUP, null), layer(CONNECTION, regularOverride ? 16 : null));
        assertThat(resolve(tree, layers).preferences().fontSize()).isEqualTo(expectedSize);
        assertThat(resolve(tree.withDisplayAppearanceProfiles(CONNECTION, List.of()), layers).preferences().fontSize())
                .isEqualTo(regularOverride ? 16 : 22);
    }

    @Test
    void keepsCompleteSnapshot() {
        var tree = ConfigurationTree.defaults().withDisplayAppearanceProfiles(APPLICATION, List.of(row(30, true, "#ff0000")))
                .withDisplayAppearanceProfiles(GROUP, List.of(row(20, false, null)));
        var result = resolve(tree, List.of(layer(ROOT, 28), layer(GROUP, null), layer(CONNECTION, null)));
        assertThat(result.preferences().fontSize()).isEqualTo(20);
        assertThat(result.preferences().fontFace()).isNull();
        assertThat(result.preferences().tintColor()).isNull();
        assertThat(result.preferences().padding()).isEqualTo(9);
        assertThat(result.contributingDisplayScopes()).containsExactly(APPLICATION, GROUP);
    }

    @Test
    void resolvesThroughEditedGroup() {
        var tree = ConfigurationTree.defaults().withDisplayAppearanceProfiles(GROUP, List.of(row(20, false, null)));
        var group = resolve(tree, List.of(layer(ROOT, 18), layer(GROUP, null)));
        assertThat(group.preferences().fontSize()).isEqualTo(20);
        assertThat(group.contributingDisplayScopes()).containsExactly(GROUP);
        var profile = resolve(tree, List.of(layer(ROOT, 18), layer(GROUP, null),
                new DisplayAppearanceResolver.Layer(CONNECTION, row(16, false, null).appearance().visual().applyTo(
                        InheritableTerminalPreferences.empty()))));
        assertThat(profile.preferences().fontSize()).isEqualTo(16);
        assertThat(profile.preferences().fontFace()).isNull();
    }

    @Test
    void fallsBackToOrdinarySettings() {
        var tree = ConfigurationTree.defaults().withDisplayAppearanceProfiles(APPLICATION, List.of(row(22, true, null)));
        var app = TerminalPreferences.defaults();
        var group = layer(GROUP, 18);
        var profile = new DisplayAppearanceResolver.Layer(CONNECTION,
                layer(CONNECTION, 16).regular().withTerminalInput(80, PastePolicy.REJECT_MULTILINE));
        var result = DisplayAppearanceResolver.resolve(app, tree, List.of(group, profile), Optional.empty());
        assertThat(result.preferences()).isEqualTo(profile.regular().applyTo(group.regular().applyTo(app)));
        assertThat(result.contributingDisplayScopes()).isEmpty();
        assertThat(resolve(tree, List.of(group, profile)).preferences().pastePolicy()).isEqualTo(PastePolicy.REJECT_MULTILINE);
    }

    private static DisplayAppearanceResolver.Layer layer(Scope scope, Integer size) {
        return new DisplayAppearanceResolver.Layer(scope, new TerminalVisualPreferences(null, size, null, null, null,
                null, null, null, null, null).applyTo(InheritableTerminalPreferences.empty()));
    }

    private static DisplayAppearanceProfile row(int size, boolean application, String tint) {
        var appearance = new TerminalVisualPreferences("DejaVu Sans Mono", size, TerminalThemeName.DARK, CursorStyle.BLOCK,
                FontRenderingMode.ANTIALIAS, null, 0, tint, 0, null);
        return new DisplayAppearanceProfile(EXTERNAL, "External", new DisplayAppearanceSnapshot(appearance, application ? 9 : null));
    }

    private static DisplayAppearanceResolver.Result resolve(ConfigurationTree tree, List<DisplayAppearanceResolver.Layer> layers) {
        return DisplayAppearanceResolver.resolve(TerminalPreferences.defaults(), tree, layers, Optional.of(EXTERNAL));
    }
}
