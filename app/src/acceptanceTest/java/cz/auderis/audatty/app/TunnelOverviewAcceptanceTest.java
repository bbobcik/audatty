package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTable;
import java.nio.file.Path;
import java.util.stream.IntStream;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class TunnelOverviewAcceptanceTest {
    @TempDir Path home;

    @Test
    void opensTheGlobalOverviewWithoutSelectingAConnection() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("The overview opens without an SSH session");
        })) {
            edt(() -> menuItem(app.frame, "Tunnel Overview…").doClick(0));
            var overview = app.dialog("Tunnel Overview");
            var columns = edt(() -> {
                var table = children(overview).filter(JTable.class::isInstance).map(JTable.class::cast)
                        .findFirst().orElseThrow();
                return IntStream.range(0, table.getColumnCount()).mapToObj(table::getColumnName).toList();
            });
            assertThat(columns).containsExactly("Name", "Mode", "Source", "Target", "Connected clients",
                    "Source → target", "Target → source", "Enabled");
            assertThat(edt(() -> buttons(overview).filter(b -> "Go to session".equals(b.getText()))
                    .noneMatch(javax.swing.AbstractButton::isEnabled))).isTrue();
        }
    }
}
