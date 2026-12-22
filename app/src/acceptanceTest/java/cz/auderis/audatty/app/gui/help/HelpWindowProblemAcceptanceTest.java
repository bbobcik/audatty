package cz.auderis.audatty.app.gui.help;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cz.auderis.audatty.app.help.HelpLibrary;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

import javax.swing.JEditorPane;
import javax.swing.JMenuBar;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.Arrays;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class HelpWindowProblemAcceptanceTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            absent.topic | This help topic could not be opened. | HELP_TOPIC_UNAVAILABLE
            net.overview | (not available)                      | UNKNOWN_HELP_REFERENCE
            """)
    void showsAndLogsAProblem(String topic, String shown, String reason) throws Exception {
        var logger = (Logger) LoggerFactory.getLogger(HelpWindow.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            var library = HelpLibrary.load();
            SwingUtilities.invokeAndWait(() -> {
                var window = new HelpWindow(library, new MenuHelpReferences(new JMenuBar()));
                window.open(topic);
                var page = components(window).filter(JEditorPane.class::isInstance).map(JEditorPane.class::cast).findFirst().orElseThrow();
                page.selectAll();
                assertThat(page.getSelectedText().replace('\u00a0', ' ')).contains(shown);
                window.dispose();
            });
        } finally {
            logger.detachAppender(events);
        }
        assertThat(events.list).extracting(ILoggingEvent::getFormattedMessage).anyMatch(message -> message.contains(reason) && message.contains(topic));
    }

    private static Stream<Component> components(Container container) {
        return Arrays.stream(container.getComponents()).flatMap(child ->
                child instanceof Container nested ? Stream.concat(Stream.of(child), components(nested)) : Stream.of(child));
    }
}
