package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.diagnostics.TunnelOverviewDialog;
import cz.auderis.audatty.ssh.SshConnectionPurpose;
import cz.auderis.audatty.ssh.SshForwardingMetrics;
import cz.auderis.audatty.ssh.SshForwardingRegistry.Snapshot;
import cz.auderis.audatty.ssh.SshForwardingRegistry.State;
import cz.auderis.audatty.ssh.SshForwardingRegistry.ToggleResult;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JLabel;
import javax.swing.JTable;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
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

    @Test
    void sortedActionsKeepTheirTunnelIdentityAcrossAReplacedRow() throws Exception {
        var shell = row("Database", SshConnectionPurpose.SHELL, 17, 2048);
        var named = row("Alternate", SshConnectionPurpose.FORWARDING, 4, 3);
        var entries = new AtomicReference<>(List.of(shell, named));
        var requested = new AtomicReference<UUID>();
        var activated = new AtomicReference<Snapshot>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("No connection is opened for the overview fixture");
        })) {
            var dialog = edt(() -> TunnelOverviewDialog.show(app.frame, new TunnelOverviewDialog.Actions(
                    entries::get, (id, generation, enabled, disconnect) -> {
                        assertThat(generation).isEqualTo(shell.generation());
                        assertThat(enabled).isFalse();
                        assertThat(disconnect).isFalse();
                        requested.set(id);
                        return CompletableFuture.completedFuture(ToggleResult.STALE);
                    }, row -> true, row -> {
                        activated.set(row);
                        return true;
                    })));
            try {
                var table = edt(() -> children(dialog).filter(JTable.class::isInstance).map(JTable.class::cast)
                        .findFirst().orElseThrow());
                var go = edt(() -> buttons(dialog).filter(b -> "Go to session".equals(b.getText())).findFirst().orElseThrow());
                var replacement = new Snapshot(UUID.randomUUID(), shell.ownerAttempt(), SshConnectionPurpose.SHELL,
                        shell.rule(), shell.sourceHost(), shell.sourcePort(), 0, State.DISABLED,
                        new SshForwardingMetrics.Snapshot(0, 0, 4096));
                edt(() -> {
                    assertThat(metric(dialog, "Tunnels")).isEqualTo("2");
                    assertThat(metric(dialog, "Connected clients")).isEqualTo("0");
                    assertThat(metric(dialog, "Source → target")).isEqualTo("2.0 KiB");
                    table.getRowSorter().toggleSortOrder(5);
                    table.getRowSorter().toggleSortOrder(5);
                    assertThat(table.getValueAt(0, 0)).isEqualTo("Database");
                    assertThat(table.getValueAt(0, 5)).isEqualTo(2048L);
                    table.setRowSelectionInterval(1, 1);
                    assertThat(go.isEnabled()).isFalse();
                    assertThat(go.getToolTipText()).isEqualTo("Independent named tunnel");
                    table.setRowSelectionInterval(0, 0);
                    assertThat(go.isEnabled()).isTrue();
                    entries.set(List.of(named, replacement));
                    buttons(dialog).filter(b -> "Disable".equals(b.getText())).findFirst().orElseThrow().doClick(0);
                });
                await(() -> shell.id().equals(requested.get()) && table.getSelectedRow() < 0);
                assertThat(edt(() -> children(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                        .anyMatch(label -> label.getText().contains("The tunnel changed")))).isTrue();
                edt(() -> {
                    assertThat(metric(dialog, "Source → target")).isEqualTo("3 B");
                    assertThat(metric(dialog, "Target → source")).isEqualTo("4.0 KiB");
                    assertThat(go.isEnabled()).isFalse();
                    assertThat(table.getValueAt(1, 0)).isEqualTo("Database");
                    table.setRowSelectionInterval(1, 1);
                    assertThat(buttons(dialog).anyMatch(button -> "Enable".equals(button.getText()) && button.isEnabled())).isTrue();
                    go.doClick(0);
                });
                assertThat(activated.get()).isEqualTo(replacement);
                assertThat(edt(dialog::isShowing)).isFalse();
            } finally {
                edt(dialog::dispose);
            }
        }
    }

    private static String metric(java.awt.Component dialog, String name) {
        return children(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .filter(label -> name.equals(label.getName())).findFirst().orElseThrow().getText();
    }

    private static Snapshot row(String name, SshConnectionPurpose purpose, long generation, long sent) {
        var rule = new SshPortForwardingRule(name, SshPortForwardingKind.LOCAL, true,
                "127.0.0.1", 15432, "db.example.test", 5432);
        return new Snapshot(UUID.randomUUID(), UUID.randomUUID(), purpose, rule, "127.0.0.1", 15432,
                generation, State.ENABLED, new SshForwardingMetrics.Snapshot(0, sent, 0));
    }
}
