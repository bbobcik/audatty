package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.TerminalPreferences;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JFormattedTextField;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class ShellTimeoutConfigurationTabTest {
    @ParameterizedTest
    @CsvSource({
            "900, 0D 00:15:00",
            "86400, 1D 00:00:00",
            "999999999, 11574D 01:46:39",
            "9223372036854775807, 106751991167300D 15:30:07"
    })
    void showsTheConfiguredDurationBesideTheSecondsField(String seconds, String display) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = ShellTimeoutConfigurationTab.build(InheritableTerminalPreferences::empty,
                    TerminalPreferences.defaults(), new SwitchingConfigurationTabModel(), "shell.timeout");
            var labels = Arrays.stream(panel.getComponents()).filter(JLabel.class::isInstance)
                    .map(JLabel.class::cast).toList();
            var duration = labels.stream().filter(label -> label.getText().equals("Hold duration (seconds)"))
                    .findFirst().orElseThrow();
            ((JFormattedTextField) duration.getLabelFor()).setText(seconds);
            assertThat(labels).extracting(JLabel::getText).contains(display);
        });
    }
}
