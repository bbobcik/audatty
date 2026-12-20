package cz.auderis.audatty.app.gui.config;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.*;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SshProfilePanelTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void retainsCustomSecondsAcrossToggleAndReload(boolean enabled) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var custom = new JCheckBox("", enabled);
            var seconds = new JSpinner(new SpinnerNumberModel(300, 1, 86400, 30));
            var panel = new SshProfilePanel(custom, seconds, new ForwardingRulesEditor(List.of()),
                    new JButton(), new JButton());
            var fallback = Arrays.stream(panel.getComponents()).filter(JLabel.class::isInstance)
                    .map(JLabel.class::cast).filter(label -> "Every 4 hours (default)".equals(label.getText()))
                    .findFirst().orElseThrow();
            assertThat(fallback.isVisible()).isEqualTo(!enabled);
            assertThat(seconds.isVisible()).isEqualTo(enabled);
            custom.doClick(0);
            assertThat(seconds.isVisible()).isEqualTo(!enabled);
            assertThat(seconds.isEnabled()).isEqualTo(!enabled);
            assertThat(fallback.isVisible()).isEqualTo(enabled);
            assertThat(seconds.getValue()).isEqualTo(300);
            custom.setSelected(enabled);
            seconds.setValue(60);
            assertThat(seconds.isEnabled()).isEqualTo(enabled);
            assertThat(fallback.isVisible()).isEqualTo(!enabled);
        });
    }
}
