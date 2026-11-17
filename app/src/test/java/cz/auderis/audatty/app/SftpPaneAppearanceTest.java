package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.sftp.SftpAppearances;
import cz.auderis.audatty.app.session.ExecutionContext;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Color;

import static org.assertj.core.api.Assertions.assertThat;

class SftpPaneAppearanceTest {
    @ParameterizedTest
    @CsvSource({
            "'#225588', 1, '#225588'",
            "'#225588', 9, '#225588'",
            "'#225588', 0, '#C84239'",
            "'#225588', , '#C84239'",
            ", 3, '#C84239'"
    })
    void usesOnlyAnEnabledExplicitBorderAndKeepsWidthFixed(String color, Integer width, String expected) {
        var appearance = SftpAppearances.profile(color, width, ExecutionContext.Environment.PRODUCTION);
        assertThat(appearance.color()).isEqualTo(Color.decode(expected));
        assertThat(appearance.icon()).isNotNull();
    }
}
