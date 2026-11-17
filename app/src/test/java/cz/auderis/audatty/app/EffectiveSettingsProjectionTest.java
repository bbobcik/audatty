package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.SourceState;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EffectiveSettingsProjectionTest {

    @ParameterizedTest
    @CsvSource({
            "internal, true, AMBIGUOUS",
            "ssh-config, true, LOCAL",
            "ssh-config, false, UNAVAILABLE"
    })
    void resolvesOnlyTheSelectedProfileAndItsSource(String secondSource, boolean attached, SourceState state) {
        var profile = new SavedServerProfile("shared", "Same label", "fixture.test", 22, "ops",
                SavedServerAuthentication.PASSWORD, "", "", InheritableTerminalPreferences.empty());
        var selected = new ServerNode(profile);
        var other = new ServerNode(profile, false, secondSource);
        var candidates = attached ? List.of(selected, other) : List.of(other);

        var explanation = MainWindowFactory.explainEffectiveSettings(ApplicationSettings.defaults(), List.of(), selected, candidates);

        assertThat(explanation.sourceState()).isEqualTo(state);
        assertThat(explanation.profile().sourceId()).isEqualTo("internal");
        assertThat(explanation.profile().profileId()).isEqualTo("shared");
        assertThat(explanation.entries().isEmpty()).isEqualTo(state != SourceState.LOCAL);
    }
}
