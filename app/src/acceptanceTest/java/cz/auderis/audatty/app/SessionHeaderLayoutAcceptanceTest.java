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
            int threshold = java.util.Arrays.stream(((Container) toolbar).getComponents()).mapToInt(tool -> tool.getPreferredSize().width).sum() + production.getPreferredSize().width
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
            assertThat(((Container) toolbar).getComponent(0).isVisible()).isFalse();
            view.setSize(72, 240);
            layout(view);
            var input = children(view).filter(component -> component.getAccessibleContext() != null
                    && "Session input mode".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            assertThat(production.getBounds().intersects(input.getBounds())).isFalse();
            assertThat(production.getBounds().intersects(countdown.getBounds())).isFalse();
            assertThat(input.getBounds().width).isEqualTo(input.getPreferredSize().width);
        });
    }

    @org.junit.jupiter.api.Test
    void movesCommandsIntoTheOverflowMenuOneAtATimeFromTheEnd() throws Exception {
        edt(() -> {
            var view = new SessionTerminalView("db", new JPanel());
            view.setInputState(true, "CONNECTED", true);
            view.setTools(java.util.stream.IntStream.range(0, 8).mapToObj(index ->
                    new SessionTerminalView.Tool("Tool " + index, "", WorkspaceIcon.RECONNECT, () -> true, () -> {})).toList());
            var toolbar = (Container) children(view).filter(component -> component.getAccessibleContext() != null
                    && "Session toolbar".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            var more = children(view).filter(component -> component.getAccessibleContext() != null
                    && "More session actions".equals(component.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
            var counts = new java.util.LinkedHashSet<Integer>();
            for (int width = 600; width >= 60; width--) {
                view.setSize(width, 100);
                layout(view);
                var visible = java.util.Arrays.stream(toolbar.getComponents()).map(Component::isVisible).toList();
                int shown = toolbar.isVisible() ? (int) visible.stream().filter(value -> value).count() : 0;
                assertThat(visible.subList(0, shown)).doesNotContain(false);
                assertThat(more.isVisible()).as("overflow at width " + width).isEqualTo(shown < 8);
                if (shown > 0) assertThat(toolbar.getWidth()).isEqualTo(toolbar.getPreferredSize().width);
                counts.add(shown);
            }
            // The overflow button needs room of its own, so the first step moves as many commands as that room takes.
            // Its width follows the platform font; every later step moves exactly one.
            int tool = toolbar.getComponent(0).getPreferredSize().width;
            int first = 7 - (more.getPreferredSize().width + 6) / tool;
            var expected = java.util.stream.IntStream.iterate(first, count -> count >= 0, count -> count - 1).boxed();
            assertThat(List.copyOf(counts)).containsExactlyElementsOf(
                    java.util.stream.Stream.concat(java.util.stream.Stream.of(8), expected).toList());
            assertThat(first).as("commands left beside the overflow button").isGreaterThanOrEqualTo(5);
        });
    }

    private static void layout(Container container) {
        container.doLayout();
        for (var child : container.getComponents()) {
            if (child instanceof Container nested) layout(nested);
        }
    }
}
