package cz.auderis.audatty.app.gui.dialog;

import org.junit.jupiter.api.Test;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

import static org.assertj.core.api.Assertions.assertThat;

class SudoApprovalDialogTest {
    @Test
    void longVerifiedIdentitiesStayReadableWithinThePreferredWidth() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var standard = SudoApprovalDialog.approvalMessage("Gateway", "operator@gateway.example.test:22");
            var endpoint = "operator@" + "long-host-label.".repeat(30) + "example.test:22";
            var wide = SudoApprovalDialog.approvalMessage("Production gateway ".repeat(12), endpoint);
            var area = (JTextArea) wide.getViewport().getView();
            assertThat(wide.getPreferredSize().width).isEqualTo(standard.getPreferredSize().width);
            assertThat(area.getLineWrap()).isTrue();
            assertThat(area.getText()).contains(endpoint, "Continue only if you expect a sudo request");
            wide.setSize(wide.getPreferredSize());
            wide.doLayout();
            area.setSize(wide.getViewport().getExtentSize().width, Short.MAX_VALUE);
            assertThat(area.getPreferredSize().height).isGreaterThan(wide.getViewport().getExtentSize().height);
        });
    }
}
