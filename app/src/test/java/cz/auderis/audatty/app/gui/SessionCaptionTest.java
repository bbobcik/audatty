package cz.auderis.audatty.app.gui;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import javax.swing.JLabel;
import static org.assertj.core.api.Assertions.assertThat;

class SessionCaptionTest {
    @ParameterizedTest
    @ValueSource(strings = {"Primary", "Standby"})
    void preservesDestinationAndOrdinal(String suffix) {
        var label = new JLabel();
        var metrics = label.getFontMetrics(label.getFont());
        var caption = new SessionCaption("North America payments infrastructure " + suffix + " #12",
                "very-long-user-name@db1.example.internal:2222");
        assertThat(caption.fit(metrics, 300)).contains(suffix + " #12", "db1", ":2222");
        assertThat(caption.fit(metrics, 1000)).isEqualTo(caption.full());
    }
}
