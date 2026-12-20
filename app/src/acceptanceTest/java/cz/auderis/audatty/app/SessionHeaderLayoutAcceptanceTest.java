package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.app.gui.shell.PresentationKeystrokeControls;
import cz.auderis.audatty.app.gui.shell.SessionAppearance;
import cz.auderis.audatty.app.gui.shell.SessionTerminalView;
import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.util.EnumMap;
import java.util.List;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.children;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.edt;
import static org.assertj.core.api.Assertions.assertThat;

class SessionHeaderLayoutAcceptanceTest {
    @ParameterizedTest
    @CsvSource({"1.0,false", "1.25,true", "1.5,true"})
    void allocatesTheToolbarOnlyWhenItsActualBoundsFit(float scale, boolean presenting) throws Exception {
        edt(() -> {
            var terminal = new cz.auderis.audatty.terminal.swing.TerminalPanel(
                    new cz.auderis.audatty.terminal.core.TerminalScreen(new cz.auderis.audatty.terminal.core.TerminalSize(25, 3), 20));
            terminal.applyPreferences(new cz.auderis.audatty.terminal.swing.TerminalPanelPreferences(
                    null, 14, null, null, null, null, java.awt.Color.ORANGE, 7, null, 0, 2));
            var view = new SessionTerminalView("db", terminal);
            view.setAppearance(new SessionAppearance("PROD", true));
            view.setShellTimeout("02:00", "Shell timeout in 02:00", WorkspaceIcon.ALARM);
            view.setTools(List.of(new SessionTerminalView.Tool("Reconnect", "", WorkspaceIcon.RECONNECT, () -> true, () -> {})));
            if (presenting) {
                var actions = new EnumMap<PresentationKeystrokeMode, Action>(PresentationKeystrokeMode.class);
                for (var mode : PresentationKeystrokeMode.values()) {
                    actions.put(mode, new AbstractAction(mode.name()) {
                        @Override public void actionPerformed(ActionEvent event) {}
                    });
                }
                view.setPresentationControls(new PresentationKeystrokeControls(actions));
            }
            children(view).filter(component -> component.getFont() != null).forEach(component -> {
                Font font = component.getFont();
                component.setFont(font.deriveFont(font.getSize2D() * scale));
            });
            Component toolbar = children(view).filter(component -> component.getAccessibleContext() != null
                    && "Session toolbar".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            Component production = children(view).filter(component -> component.getAccessibleContext() != null
                    && "Production".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            Component countdown = children(view).filter(component -> component.getAccessibleContext() != null
                    && "Shell timeout in 02:00".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            var title = children(view).filter(component -> component.getAccessibleContext() != null
                    && "db".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            var headerInsets = ((JPanel) title.getParent()).getInsets();
            int threshold = toolbar.getPreferredSize().width + production.getPreferredSize().width
                    + countdown.getPreferredSize().width + title.getPreferredSize().width + 22 + 4 * 6
                    + headerInsets.left + headerInsets.right + view.getInsets().left + view.getInsets().right;
            view.setSize(threshold, 240);
            layout(view);
            assertThat(toolbar.isVisible()).as("toolbar with room for the complete short title").isTrue();
            var bounds = SwingUtilities.convertRectangle(toolbar.getParent(), toolbar.getBounds(), view);
            assertThat(bounds.y + bounds.height).isLessThanOrEqualTo(SwingUtilities.convertPoint(terminal, 0, 0, view).y);
            assertThat(bounds.x + bounds.width).isLessThanOrEqualTo(view.getWidth() - view.getInsets().right);
            System.out.printf("scale=%s width=%d toolbar=%s terminal=%s%n", scale, threshold, bounds, terminal.getBounds());
            view.setSize(threshold - 1, 240);
            layout(view);
            assertThat(toolbar.isVisible()).isFalse();
            view.setSize(72, 240);
            layout(view);
            var input = children(view).filter(component -> component.getAccessibleContext() != null
                    && "Session input mode".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            assertThat(production.getBounds().intersects(input.getBounds())).isFalse();
            assertThat(production.getBounds().intersects(countdown.getBounds())).isFalse();
            assertThat(input.getBounds().width).isEqualTo(input.getPreferredSize().width);
        });
    }

    private static void layout(Container container) {
        container.doLayout();
        for (var child : container.getComponents()) {
            if (child instanceof Container nested) layout(nested);
        }
    }
}
