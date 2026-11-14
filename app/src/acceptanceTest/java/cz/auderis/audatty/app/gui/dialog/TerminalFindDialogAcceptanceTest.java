package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Drives the production Find dialog against a real terminal panel. */
class TerminalFindDialogAcceptanceTest {
    @Test
    void shouldFindNextAndPreviousInTerminalHistory() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(30, 3), 20));
            panel.acceptOutput("first needle\r\nsecond needle\r\nthird\r\nfourth".getBytes(StandardCharsets.UTF_8));
            TerminalFindDialog dialog = new TerminalFindDialog(null, "synthetic", panel);
            try {
                List<Component> components = descendants(dialog.getContentPane());
                JTextField query = components.stream().filter(JTextField.class::isInstance).map(JTextField.class::cast).findFirst().orElseThrow();
                JButton next = button(components, "Next");
                JButton previous = button(components, "Previous");
                query.setText("needle");
                next.doClick();
                assertThat(panel.selectedText()).isEqualTo("needle");
                long first = panel.screen().scrolledLineCount() - panel.scrollOffset();
                next.doClick();
                assertThat(panel.selectedText()).isEqualTo("needle");
                long second = panel.screen().scrolledLineCount() - panel.scrollOffset();
                assertThat(second).isGreaterThan(first);
                previous.doClick();
                assertThat(panel.screen().scrolledLineCount() - panel.scrollOffset()).isEqualTo(first);
            } finally {
                dialog.dispose();
            }
        });
    }

    private static JButton button(List<Component> components, String text) {
        return components.stream().filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> text.equals(button.getText())).findFirst().orElseThrow();
    }

    private static List<Component> descendants(Container parent) {
        List<Component> result = new ArrayList<>();
        for (Component child : parent.getComponents()) {
            result.add(child);
            if (child instanceof Container container) result.addAll(descendants(container));
        }
        return result;
    }
}
