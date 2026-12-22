package cz.auderis.audatty.app.gui.help;

import cz.auderis.audatty.app.gui.shell.MenuCommands;
import cz.auderis.audatty.app.help.HelpLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class HelpPaneTest {
    /** The page beside its scroll bar in the smallest help window. */
    private static final int NARROW_WIDTH = 490;

    static Stream<String> shippedTopics() throws IOException {
        return HelpLibrary.load().sections().stream().flatMap(section -> section.topics().stream()).map(HelpLibrary.Topic::id);
    }

    @ParameterizedTest
    @MethodSource("shippedTopics")
    void laysOutEveryTopicWithoutHorizontalOverflow(String topic) throws Exception {
        var library = HelpLibrary.load();
        SwingUtilities.invokeAndWait(() -> {
            var pane = new HelpPane(library, target -> { });
            try {
                pane.show(topic, new MenuHelpReferences(menuBar(action("Any"))).resolve(library.html(topic), command -> { }));
            } catch (IOException failure) {
                throw new AssertionError(failure);
            }
            pane.setSize(NARROW_WIDTH, Short.MAX_VALUE);
            assertThat(pane.getUI().getRootView(pane).getMinimumSpan(javax.swing.text.View.X_AXIS)).isLessThanOrEqualTo(NARROW_WIDTH);
            assertThat(pane.getPreferredSize().height).isGreaterThan(100);
        });
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            490, 446
            900, 640
            """)
    void shrinksAnImageThatIsWiderThanThePage(int pageWidth, int imageWidth) throws Exception {
        var library = HelpLibrary.load();
        SwingUtilities.invokeAndWait(() -> {
            var pane = new HelpPane(library, target -> { });
            try {
                pane.show("Image", library.html("session.windows"));
            } catch (IOException failure) {
                throw new AssertionError(failure);
            }
            pane.setSize(pageWidth, Short.MAX_VALUE);
            // The rows that hold the images exist only after a layout.
            assertThat(pane.getPreferredSize().height).isPositive();
            assertThat(imageWidths(pane.getUI().getRootView(pane))).isNotEmpty().allMatch(width -> Math.abs(width - imageWidth) <= 1);
        });
    }

    private static List<Float> imageWidths(javax.swing.text.View view) {
        if (view instanceof javax.swing.text.html.ImageView) return List.of(view.getPreferredSpan(javax.swing.text.View.X_AXIS));
        var widths = new ArrayList<Float>();
        for (int index = 0; index < view.getViewCount(); index++) widths.addAll(imageWidths(view.getView(index)));
        return widths;
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            1, help:first
            2, https://example.com/
            3, help:first
            """)
    void opensTheLinkReachedWithTab(int tabs, String expected) throws Exception {
        var opened = new ArrayList<String>();
        var library = HelpLibrary.load();
        SwingUtilities.invokeAndWait(() -> {
            var pane = new HelpPane(library, opened::add);
            try {
                pane.show("Links", "<html><body><p>A <a href=\"help:first\">first <b>link</b></a> and <a href=\"https://example.com/\">another</a></p></body></html>");
            } catch (IOException failure) {
                throw new AssertionError(failure);
            }
            pane.setSize(NARROW_WIDTH, 200);
            for (int count = 0; count < Math.min(tabs, 2); count++) press(pane, "help-next-link");
            if (tabs > 2) press(pane, "help-previous-link");
            press(pane, "help-open-link");
        });
        assertThat(opened).containsExactly(expected);
    }

    private static void press(HelpPane pane, String action) {
        pane.getActionMap().get(action).actionPerformed(new ActionEvent(pane, ActionEvent.ACTION_PERFORMED, null));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            one, 3, 1, 3
            one, 3, 2, 10
            one, 3, 4, 3
            zzz, 0, 1, 0
            """)
    void findsEachMatchInTurn(String query, int matches, int presses, int selectionStart) throws Exception {
        var library = HelpLibrary.load();
        SwingUtilities.invokeAndWait(() -> {
            var pane = new HelpPane(library, target -> { });
            try {
                pane.show("Find", "<html><body><p>x One two one ONE</p></body></html>");
            } catch (IOException failure) {
                throw new AssertionError(failure);
            }
            pane.setSize(NARROW_WIDTH, 200);
            pane.setCaretPosition(0);
            int found = 0;
            for (int count = 0; count < presses; count++) found = pane.find(query, true);
            assertThat(found).isEqualTo(matches);
            if (matches > 0) assertThat(pane.getSelectedText()).isEqualToIgnoringCase(query);
        });
    }

    @Test
    void namesCommandsWithoutTheSessionShownInTheMenu() {
        var action = MenuCommands.identify(action("Disconnect Session"), "connection.disconnect");
        action.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke("ctrl shift D"));
        action.putValue(Action.NAME, "Disconnect private-host");
        var references = new MenuHelpReferences(menuBar(action));

        assertThat(references.menuPath("connection.disconnect")).contains(List.of("Session", "More", "Disconnect Session"));
        assertThat(references.shortcut("connection.disconnect")).contains("Ctrl+Shift+D");
        assertThat(references.menuPath("absent")).isEmpty();
        assertThat(references.shortcuts().get("Session")).containsExactly(Map.entry("Ctrl+Shift+D", "Disconnect Session"));
    }

    private static JMenuBar menuBar(Action action) {
        var more = new JMenu("More");
        more.add(new JMenuItem(action));
        var session = new JMenu("Session");
        session.add(more);
        var bar = new JMenuBar();
        bar.add(session);
        return bar;
    }

    private static Action action(String name) {
        return new AbstractAction(name) {
            private static final long serialVersionUID = 1L;
            @Override public void actionPerformed(ActionEvent event) { }
        };
    }
}
