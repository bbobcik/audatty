package cz.auderis.audatty.app.gui.session;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.*;
import java.awt.Point;
import java.awt.Font;
import static org.assertj.core.api.Assertions.assertThat;

class SessionInspectorTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void preservesManualScrollAndSelectionAcrossRefresh(boolean selected) throws Exception {
        var font = new Font(Font.MONOSPACED, Font.PLAIN, 14);
        var text = "a rather long line of technical details ".repeat(4) + "\n";
        var area = new JTextArea();
        var viewport = new JViewport();
        var reading = new Point(50, 450);
        SwingUtilities.invokeAndWait(() -> {
            viewport.setView(area);
            viewport.setSize(300, 140);
            SessionInspector.replaceIfChanged(area, text.repeat(80), font);
            viewport.doLayout();
            if (selected) area.select(22, 38);
        });
        SwingUtilities.invokeAndWait(() -> {
            viewport.setViewPosition(reading);
            SessionInspector.replaceIfChanged(area, text.repeat(80) + "updated", font);
        });
        SwingUtilities.invokeAndWait(() -> {
            assertThat(viewport.getViewPosition()).isEqualTo(reading);
            assertThat(area.getSelectedText()).isEqualTo(selected ? text.substring(22, 38) : null);
            SessionInspector.replaceIfChanged(area, "short", font);
        });
        SwingUtilities.invokeAndWait(() -> assertThat(viewport.getViewPosition()).isEqualTo(new Point()));
    }
}
