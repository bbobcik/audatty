package cz.auderis.audatty.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

class AboutPanelTest {
    @Test
    void includesBuildMetadataTransparentMascotAndScrollableCredits() throws Exception {
        LocalDate date = LocalDate.parse(AudattyVersion.buildDate());
        SwingUtilities.invokeAndWait(() -> {
            var panel = AboutPanel.create(() -> { });
            var labels = Arrays.stream(panel.getComponents()).filter(JLabel.class::isInstance)
                    .map(JLabel.class::cast).toList();
            assertThat(labels).extracting(JLabel::getText).contains("Audatty", "Library licenses");
            assertThat(labels).anyMatch(label -> label.getIcon() != null);
            assertThat(labels).anyMatch(label -> label.getText().contains(System.getProperty("audatty.expectedVersion"))
                    && label.getText().contains(date.toString()));
            var link = Arrays.stream(panel.getComponents()).filter(JButton.class::isInstance)
                    .map(JButton.class::cast).findFirst().orElseThrow();
            assertThat(link.getText()).contains("Developed by Auderis");
            assertThat(link.getToolTipText()).isEqualTo("https://auderis.online/");
            var scroll = Arrays.stream(panel.getComponents()).filter(JScrollPane.class::isInstance)
                    .map(JScrollPane.class::cast).findFirst().orElseThrow();
            var table = (JTable) scroll.getViewport().getView();
            assertThat(table.getPreferredSize().height).isGreaterThan(table.getPreferredScrollableViewportSize().height);
            assertThat(table.isCellEditable(0, 0)).isFalse();
            var credits = new java.util.HashMap<String, String>();
            for (int row = 0; row < table.getRowCount(); row++) {
                credits.put(table.getValueAt(row, 0).toString(), table.getValueAt(row, 1).toString());
            }
            assertThat(credits).containsEntry("FlatLaf", "Apache 2.0").containsEntry("SLF4J", "MIT")
                    .containsEntry("Logback", "EPL 2.0 or LGPL 2.1").containsKey("Apache MINA SSHD");
        });
    }

    @Test
    void opensOnlyTheDeveloperWebsite() {
        var requests = new ArrayList<URI>();
        AboutPanel.openWebsite(requests::add, message -> fail(message));
        assertThat(requests).containsExactly(URI.create("https://auderis.online/"));
    }

    static Stream<AboutPanel.Browser> unavailableBrowsers() {
        return Stream.of(uri -> { throw new IOException("private"); },
                uri -> { throw new UnsupportedOperationException("private"); },
                uri -> { throw new SecurityException("private"); });
    }

    @ParameterizedTest
    @MethodSource("unavailableBrowsers")
    void reportsTheSameSafeRecoveryToTheUserAndLog(AboutPanel.Browser browser) {
        Logger logger = (Logger) LoggerFactory.getLogger(AboutPanel.class);
        var captured = new ListAppender<ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        try {
            var warnings = new ArrayList<String>();
            AboutPanel.openWebsite(browser, warnings::add);
            assertThat(warnings).containsExactly("The browser did not open. Open https://auderis.online/ manually.");
            assertThat(captured.list).singleElement().satisfies(event ->
                    assertThat(event.getFormattedMessage()).contains("BROWSER_LAUNCH_FAILED", warnings.getFirst())
                            .doesNotContain("private"));
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }
}
