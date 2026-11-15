package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class CommandHistorySettingsTest {
    @ParameterizedTest
    @CsvSource(value = {"0:null", "3:#B45309", "127:null", "128:#B91C1C", "255:#B91C1C", "256:null", "null:null"},
               delimiter = ':', nullValues = "null")
    void defaultsMatchOnlyTheDesignatedCodes(Integer exitCode, String color) {
        assertThat(CommandHistorySettings.defaults().colorFor(exitCode)).isEqualTo(color);
    }

    @ParameterizedTest
    @CsvSource(value = {"0:null", "2:#008080", "3:#024375", "4:#024375", "128:#024375", "255:null"},
               delimiter = ':', nullValues = "null")
    void acceptsListsAndInclusiveRangesAndUsesTheFirstMatch(Integer exitCode, String color) {
        var settings = new CommandHistorySettings(
                new CommandHistorySettings.ExitHighlight("3 - 4, 128", "#024375"),
                new CommandHistorySettings.ExitHighlight("2-3", "#008080"));
        assertThat(settings.colorFor(exitCode)).isEqualTo(color);
        assertThat(new CommandHistorySettings(new CommandHistorySettings.ExitHighlight(" ", "#008080"),
                settings.second()).colorFor(4)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "256", "9-3", "1,,3", "3,", "3-", "one", "2147483648"})
    void rejectsAmbiguousOrOutOfRangeCodes(String codes) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new CommandHistorySettings.ExitHighlight(codes, "#FF8844"))
                .withMessageContaining("0 to 255");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "red", "#abc", "#11223344"})
    void rejectsNonHexColors(String color) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new CommandHistorySettings.ExitHighlight("3", color))
                .withMessageContaining("#RRGGBB");
    }
}
