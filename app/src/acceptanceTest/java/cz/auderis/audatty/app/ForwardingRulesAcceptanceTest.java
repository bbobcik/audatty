package cz.auderis.audatty.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cz.auderis.audatty.settings.PortForwardingKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

import javax.swing.AbstractButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import java.awt.Component;
import java.nio.file.Files;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class ForwardingRulesAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @CsvSource({"LOCAL, 8080, true", "REMOTE, 8080, true", "DYNAMIC, 1080, false"})
    void shouldAddARuleWithTypeSpecificDefaults(PortForwardingKind kind, String listenPort, boolean hasDestination)
            throws Exception {
        try (var app = openNetworkSettings()) {
            byte[] original = Files.readAllBytes(app.settingsFile);
            edt(() -> assertThat(button(app.frame, "Add Rule…").isEnabled()).isTrue());
            app.clickLater("Add Rule…");
            var dialog = app.dialog("Add Forwarding Rule");
            edt(() -> {
                field(dialog, "Type", JComboBox.class).setSelectedItem(kind);
                assertThat(field(dialog, "Listen host", JTextField.class).getText()).isEqualTo("127.0.0.1");
                assertThat(field(dialog, "Listen port", JTextField.class).getText()).isEqualTo(listenPort);
                var destination = field(dialog, "Destination host", JTextField.class);
                assertThat(destination.isShowing()).isEqualTo(hasDestination);
                if (hasDestination) assertThat(destination.getText()).isEqualTo("127.0.0.1");
                field(dialog, "Name", JTextField.class).setText("Rule with spaces");
            });
            app.answer(dialog, "Add Rule");
            await(() -> button(app.frame, "Save All").isEnabled());
            assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(original);
            edt(() -> button(app.frame, "Save All").doClick(0));
            var rules = edt(() -> app.profile("gateway").profile.portForwardingRules());
            assertThat(rules).singleElement().satisfies(rule -> {
                assertThat(rule.kind()).isEqualTo(kind);
                assertThat(rule.name()).isEqualTo("Rule with spaces");
                assertThat(rule.enabled()).isTrue();
                assertThat(rule.bindPort()).isEqualTo(Integer.parseInt(listenPort));
                assertThat(rule.targetHost()).isEqualTo(hasDestination ? "127.0.0.1" : "");
                assertThat(rule.targetPort()).isEqualTo(hasDestination ? 80 : 0);
            });
            assertThat(Files.readString(app.settingsFile)).contains(rules.getFirst().id());
        }
    }

    @Test
    void shouldValidateAndKeepRuleIdentityThroughEditAndRevert() throws Exception {
        var logger = (Logger) LoggerFactory.getLogger("cz.auderis.audatty.app.gui.config.ForwardingRuleDialog");
        var messages = new ListAppender<ILoggingEvent>();
        messages.start();
        logger.addAppender(messages);
        try (var app = openNetworkSettings()) {
            edt(() -> assertThat(button(app.frame, "Add Rule…").isEnabled()).isTrue());
            app.clickLater("Add Rule…");
            var add = app.dialog("Add Forwarding Rule");
            edt(() -> {
                field(add, "Listen port", JTextField.class).setText("65536");
                button(add, "Add Rule").doClick(0);
                assertThat(add.isShowing()).isTrue();
                assertThat(children(add).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                        .map(JLabel::getText)).contains("Enter a listen port from 1 to 65535.");
                assertThat(messages.list).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
                        "Edit forwarding rule failed reason=INVALID_FORWARDING_RULE. Enter a listen port from 1 to 65535.");
                assertThat(ruleTable(app).getRowCount()).isZero();
                field(add, "Listen port", JTextField.class).setText("15432");
                button(add, "Add Rule").doClick(0);
            });
            await(() -> button(app.frame, "Save All").isEnabled());
            edt(() -> button(app.frame, "Save All").doClick(0));
            var original = edt(() -> app.profile("gateway").profile.portForwardingRules().getFirst());
            edt(() -> ruleTable(app).setRowSelectionInterval(0, 0));
            app.clickLater("Edit Rule…");
            var edit = app.dialog("Edit Forwarding Rule");
            edt(() -> {
                assertThat(field(edit, "Listen port", JTextField.class).getText()).isEqualTo("15432");
                field(edit, "Name", JTextField.class).setText("Edited rule");
                field(edit, "Enabled", JCheckBox.class).setSelected(false);
                button(edit, "Apply Changes").doClick(0);
            });
            await(() -> button(app.frame, "Save All").isEnabled());
            edt(() -> button(app.frame, "Save All").doClick(0));
            var edited = edt(() -> app.profile("gateway").profile.portForwardingRules().getFirst());
            assertThat(edited.id()).isEqualTo(original.id());
            assertThat(edited.name()).isEqualTo("Edited rule");
            assertThat(edited.enabled()).isFalse();
            edt(() -> {
                ruleTable(app).setRowSelectionInterval(0, 0);
                button(app.frame, "Remove Rule").doClick(0);
                assertThat(ruleTable(app).getRowCount()).isZero();
                assertThat(button(app.frame, "Save All").isEnabled()).isTrue();
                button(app.frame, "Revert All").doClick(0);
                assertThat(ruleTable(app).getRowCount()).isOne();
                assertThat(button(app.frame, "Save All").isEnabled()).isFalse();
            });
        } finally {
            logger.detachAppender(messages);
            messages.stop();
        }
    }

    @Test
    void shouldDiscardACancelledRule() throws Exception {
        try (var app = openNetworkSettings()) {
            app.clickLater("Add Rule…");
            var dialog = app.dialog("Add Forwarding Rule");
            edt(() -> {
                var listenPort = field(dialog, "Listen port", JTextField.class);
                listenPort.setText("15000");
                field(dialog, "Type", JComboBox.class).setSelectedItem(PortForwardingKind.DYNAMIC);
                assertThat(listenPort.getText()).isEqualTo("15000");
                button(dialog, "Cancel").doClick(0);
            });
            await(() -> !dialog.isShowing());
            edt(() -> {
                assertThat(ruleTable(app).getRowCount()).isZero();
                assertThat(button(app.frame, "Save All").isEnabled()).isFalse();
            });
        }
    }

    private GuiWorkspaceFixture openNetworkSettings() throws Exception {
        var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("Editing a rule must not open a connection");
        });
        app.select(edt(() -> app.profile("gateway")));
        edt(() -> {
            var tabs = children(app.frame).filter(JTabbedPane.class::isInstance).map(JTabbedPane.class::cast)
                    .filter(tab -> tab.indexOfTab("SSH") >= 0).findFirst().orElseThrow();
            tabs.setSelectedIndex(tabs.indexOfTab("SSH"));
        });
        return app;
    }

    private static JTable ruleTable(GuiWorkspaceFixture app) {
        return children(app.frame).filter(JTable.class::isInstance).map(JTable.class::cast)
                .filter(table -> table.isShowing()).findFirst().orElseThrow();
    }

    private static AbstractButton button(Component root, String text) {
        return buttons(root).filter(button -> text.equals(button.getText())).findFirst()
                .orElseThrow(() -> new AssertionError("Missing button " + text));
    }

    private static <T extends Component> T field(Component root, String text, Class<T> type) {
        return children(root).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .filter(label -> text.equals(label.getText())).map(JLabel::getLabelFor)
                .map(type::cast).findFirst().orElseThrow();
    }
}
