package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ShellTimeoutSettingsTest {
    @ParameterizedTest
    @ValueSource(longs = {1, 86_401, 999_999_999, Long.MAX_VALUE})
    void preservesLongHoldDurationsInSettings(long seconds) throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var settings = mapper.readValue("{\"holdSeconds\":" + seconds + "}", ShellTimeoutSettings.class);
        assertThat(settings.holdSeconds()).isEqualTo(seconds);
        assertThat(mapper.readValue(mapper.writeValueAsString(settings), ShellTimeoutSettings.class)).isEqualTo(settings);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void inheritsThePolicyUnlessTheProfileOverridesIt(boolean override) throws Exception {
        var group = new ShellTimeoutSettings(ShellTimeoutSettings.Source.FIXED, 300, 60,
                ShellTimeoutSettings.Hold.WHEN_UNATTENDED, 600, "site_hold", true, false);
        var profile = new ShellTimeoutSettings(null, 0, 120, null, 900, null, false, false);
        var inherited = InheritableTerminalPreferences.empty().withShellTimeout(group).applyTo(TerminalPreferences.defaults());
        var effective = InheritableTerminalPreferences.empty().withShellTimeout(override ? profile : null).applyTo(inherited);
        var mapper = new SettingsJsonMapper().objectMapper();
        assertThat(mapper.readValue(mapper.writeValueAsString(effective), TerminalPreferences.class).shellTimeout())
                .isEqualTo(override ? profile : group);
        assertThat(TerminalPreferences.defaults().shellTimeout().hold()).isEqualTo(ShellTimeoutSettings.Hold.OFF);
    }
}
