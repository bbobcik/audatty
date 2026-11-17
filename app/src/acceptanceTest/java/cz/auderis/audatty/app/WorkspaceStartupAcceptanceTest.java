package cz.auderis.audatty.app;

import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.workspace.WorkspaceProfiles;
import cz.auderis.audatty.app.workspace.WorkspaceProfileMigration;
import cz.auderis.audatty.app.workspace.WorkspaceLayout;
import cz.auderis.audatty.app.workspace.AnonymousWorkspaceLayouts;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.SwingUtilities;
import java.awt.Rectangle;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceStartupAcceptanceTest {
    @TempDir Path home;

    @Test
    void restoresOnlyGeometryAndShowsAtMostFiveRecentProfiles() throws Exception {
        var directory = Files.createDirectories(home.resolve(".audatty"));
        var mapper = new SettingsJsonMapper();
        var store = new WorkspaceProfiles(directory, mapper);
        WorkspaceProfile mostRecent = null;
        for (String name : List.of("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Zulu")) {
            mostRecent = new WorkspaceProfile(UUID.randomUUID(), name, List.of(
                    new WorkspaceProfile.Slot(UUID.randomUUID(), "Gateway", "server:internal:gateway")), List.of(), null);
            store.replace(null, mostRecent);
        }
        store.markOpened(mostRecent.id());
        var setup = edt(() -> DisplaySetup.current().orElseThrow());
        var screen = setup.screens().getFirst();
        var wanted = new Rectangle(screen.x() + 80, screen.y() + 80, 1000, 600);
        var bounds = edt(() -> WindowPlacementSupport.placementOf(wanted, false));
        new AnonymousWorkspaceLayouts(directory, mapper).save(setup,
                new WorkspaceArrangement.Shell(bounds, null, UiLayoutSettings.ChromeVisibility.defaults(), null, 260));
        var connects = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            connects.incrementAndGet();
            throw new AssertionError("Startup must not open an SSH connection");
        })) {
            await(() -> app.frame.getBounds().equals(wanted));
            var buttons = edt(() -> children(app.frame).filter(JButton.class::isInstance).map(JButton.class::cast)
                    .filter(button -> button.getText() != null
                            && List.of("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Zulu").contains(button.getText())).toList());
            assertThat(buttons).extracting(JButton::getText).containsExactly("Zulu", "Alpha", "Bravo", "Charlie", "Delta");
            SwingUtilities.invokeLater(() -> buttons.get(1).doClick(0));
            app.answer(app.dialog("Restore Workspace Profile"), "Cancel");
            assertThat(store.read().recent()).containsExactly(mostRecent.id());
            assertThat(connects).hasValue(0);
        }
    }

    @Test
    void closingAnUnsavedNamedLayoutPreservesAnonymousStartupGeometry() throws Exception {
        var directory = Files.createDirectories(home.resolve(".audatty"));
        var mapper = new SettingsJsonMapper();
        var setup = edt(() -> DisplaySetup.current().orElseThrow());
        var screen = setup.screens().getFirst();
        var anonymous = new Rectangle(screen.x() + 60, screen.y() + 60, 1000, 600);
        var named = new Rectangle(screen.x() + 150, screen.y() + 100, 1000, 600);
        var shell = new AnonymousWorkspaceLayouts(directory, mapper);
        shell.save(setup, new WorkspaceArrangement.Shell(edt(() -> WindowPlacementSupport.placementOf(anonymous, false)),
                null, UiLayoutSettings.ChromeVisibility.defaults(), null, 260));
        var namedFile = new WorkspaceProfiles(directory, mapper);
        var legacy = new WorkspaceLayout(List.of(new WorkspaceLayout.Slot("Control", "server:internal:gateway", null)), "Control",
                edt(() -> WindowPlacementSupport.placementOf(named, false)), null,
                UiLayoutSettings.ChromeVisibility.defaults(), null, 260);
        var profile = WorkspaceProfileMigration.fromLayout("Operations", legacy);
        namedFile.replace(null, profile);

        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            SwingUtilities.invokeLater(() -> app.factory.reviewSavedWorkspace(app.frame, profile.name()));
            app.answer(app.dialog("Restore Workspace Profile"), "Review Connections");
            app.answer(app.dialog("Open Saved Connection"), "Connect");
            app.answer(app.dialog("Workspace Restore Result"), "OK");
            await(() -> app.frame.getBounds().equals(named));
            edt(() -> app.frame.setLocation(named.x + 100, named.y + 40));
            edt(() -> app.sessions().toList().forEach(app.factory::closeSession));
            await(() -> app.sessions().findAny().isEmpty());
            SwingUtilities.invokeLater(() -> app.frame.dispatchEvent(new WindowEvent(app.frame, WindowEvent.WINDOW_CLOSING)));
            await(() -> !app.frame.isDisplayable());
        }
        assertThat(namedFile.read().profiles()).containsExactly(profile);
        assertThat(shell.read().exact(setup).orElseThrow().main())
                .isEqualTo(edt(() -> WindowPlacementSupport.placementOf(anonymous, false)));
        try (var restarted = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("Startup must not open an SSH connection");
        })) {
            await(() -> restarted.frame.getBounds().equals(anonymous));
        }
    }
}
