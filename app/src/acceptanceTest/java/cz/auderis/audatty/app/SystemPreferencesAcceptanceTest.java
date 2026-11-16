package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.SystemPreferences.WakePolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.JRadioButton;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SystemPreferencesAcceptanceTest {
    @TempDir Path home;

    @Test
    void savesWakePreferenceAndValidHistoryColors() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> { throw new AssertionError("Unexpected SSH login"); })) {
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Settings…").doClick(0));
            var dialog = app.dialog("Settings");
            edt(() -> {
                var tabs = children(dialog).filter(JTabbedPane.class::isInstance).map(JTabbedPane.class::cast)
                        .findFirst().orElseThrow();
                tabs.setSelectedIndex(tabs.indexOfTab("System"));
                var gestureInterval = field(dialog, "Double-tap interval (ms)");
                assertThat(gestureInterval.getText()).isEqualTo("250");
                gestureInterval.setText("425");
                var radio = buttons(dialog).filter(button -> button instanceof JRadioButton
                                && "Reconnect if local IP addresses are unchanged".equals(button.getText()))
                        .findFirst().orElseThrow();
                radio.doClick(0);
                field(dialog, "Category 1 exit codes").setText("255-128");
                assertThat(save(dialog).isEnabled()).isFalse();
                field(dialog, "Category 1 exit codes").setText("4-6, 12");
                field(dialog, "Category 1 timestamp color").setText("#446688");
                assertThat(save(dialog).isEnabled()).isTrue();
            });
            app.answer(dialog, "Save");
            await(() -> !dialog.isShowing());
            var settings = new ApplicationSettingsStore(app.settingsFile, new SettingsJsonMapper()).load().systemPreferences();
            assertThat(settings.wakePolicy()).isEqualTo(WakePolicy.IF_IP_UNCHANGED);
            assertThat(settings.gestureIntervalMillis()).isEqualTo(425);
            assertThat(settings.commandHistory().colorFor(5)).isEqualTo("#446688");
            assertThat(settings.commandHistory().colorFor(134)).isEqualTo("#B91C1C");
        }
    }

    private static JTextField field(Component parent, String name) {
        return children(parent).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                .filter(field -> name.equals(field.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
    }

    private static JButton save(Component dialog) {
        return buttons(dialog).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> "Save".equals(button.getText())).findFirst().orElseThrow();
    }
}
