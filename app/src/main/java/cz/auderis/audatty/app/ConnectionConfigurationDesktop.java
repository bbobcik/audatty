package cz.auderis.audatty.app;

import cz.auderis.audatty.app.config.ConfigurationEditorPanel;
import cz.auderis.audatty.app.config.ConfigurationTarget;
import cz.auderis.audatty.app.gui.config.*;
import cz.auderis.audatty.app.gui.connection.*;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.session.ConnectionTreeLookup;
import cz.auderis.audatty.settings.*;
import cz.auderis.audatty.ssh.*;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import org.slf4j.Logger;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Coordinates configuration editor drafts and reviewed profile operations. */
final class ConnectionConfigurationDesktop {
    interface Desktop {
        ApplicationSettings settings();
        boolean acceptsSessions();
        boolean canLeaveEditor();
        boolean isUniqueLocalGroup(GroupNode group);
        boolean isEditableVisualProfile(ServerNode server);
        GroupIdentity groupIdentity(GroupNode group);
        InputSequenceDesktop inputSequences();
        JComponent snippetVariables(JFrame frame, Object owner);
        TerminalPreferences ancestorTerminalPreferences(GroupNode group);
        TerminalPreferences ancestorTerminalPreferences(ServerNode server);
        EffectiveConnectionSettings ancestorEffectiveSettings(ServerNode server);
        EffectiveConnectionExplanation explainEffectiveSettings(ServerNode server);
        EffectiveConnectionSettings effectiveSettings(ServerNode server);
        DisplayAppearanceDialog.ReferenceDisplay referenceDisplay(JFrame frame);
        List<DisplayAppearanceResolver.Layer> appearanceLayers(Object owner);
        DefaultMutableTreeNode findNode(Object owner);
        void open(JFrame frame, ServerNode server);
        void openSftpTransfer(JFrame frame, ServerNode server);
        void openReviewed(JFrame frame, ServerNode server, SshConnectionParameters parameters, BooleanSupplier current);
        boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish);
        void nodeChanged(DefaultMutableTreeNode node);
        void refreshVisuals();
        Object workspaceOwner();
        void status(String text);
        void problem(Component owner, String operation, String reason, String recovery);
    }
    private final Desktop desktop;
    private final SshClientFactory keyEnrollmentClientFactory;
    private final HostKeyPolicy keyEnrollmentHostKeyPolicy;
    private final Logger log;
    ConnectionConfigurationDesktop(Desktop desktop, SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy, Logger log) {
        this.desktop = desktop; this.keyEnrollmentClientFactory = clientFactory; this.keyEnrollmentHostKeyPolicy = hostKeyPolicy; this.log = log;
    }

    MainWindowConfigurationController controller(Object editorOwner) {
        return new MainWindowConfigurationController() {
            @Override
            public boolean commitDraft(JFrame frame, ConfigurationTarget target, ConfigurationDraft baseline, ConfigurationDraft candidate) {
                return commitConfigurationDraft(frame, editorOwner, target, baseline, candidate);
            }

            @Override
            public List<DisplayAppearanceProfile> displayAppearanceProfiles() {
                var scope = appearanceScope(editorOwner);
                return scope == null ? List.of() : desktop.settings().configurationTree().displayAppearanceProfiles(scope);
            }

            @Override
            public Function<InheritableTerminalPreferences, DisplayAppearanceDialog.Context> displayAppearanceContext(JFrame frame) {
                var reference = desktop.referenceDisplay(frame);
                var scope = appearanceScope(editorOwner);
                if (reference == null || scope == null) return null;
                return regular -> new DisplayAppearanceDialog.Context(reference, false, (display, rows) -> {
                    var settings = desktop.settings();
                    var tree = settings.configurationTree().withDisplayAppearanceProfiles(scope, rows);
                    var layers = desktop.appearanceLayers(editorOwner).stream()
                            .map(layer -> scope.equals(layer.scope()) ? new DisplayAppearanceResolver.Layer(scope, regular) : layer)
                            .toList();
                    return DisplayAppearanceResolver.resolve(settings.terminalPreferences(), tree, layers, Optional.of(display));
                });
            }

            @Override
            public ConfigurationEditorPanel.SequenceEditor inputSequences(JFrame frame) {
                if (editorOwner instanceof GroupNode group && desktop.isUniqueLocalGroup(group)) {
                    var location = new InputSequenceDesktop.SequenceLocation(ScopedInputSequences.Scope.group(desktop.groupIdentity(group)), null,
                            "Group · " + group.name(), () -> desktop.isUniqueLocalGroup(group));
                    return desktop.inputSequences().createSequenceEditor(frame, location);
                }
                if (editorOwner instanceof ServerNode server && desktop.isEditableVisualProfile(server)) {
                    return desktop.inputSequences().createSequenceEditor(frame,
                            desktop.inputSequences().connectionSequenceLocation(server));
                }
                return null;
            }

            @Override
            public JComponent snippetVariables(JFrame frame) {
                return desktop.snippetVariables(frame, editorOwner);
            }

            @Override
            public TerminalPreferences ancestorTerminalPreferences(GroupConfigurationModel group) {
                return desktop.ancestorTerminalPreferences((GroupNode) group);
            }

            @Override
            public SessionAttentionSettings ancestorNotifications(GroupConfigurationModel group) {
                var row = desktop.findNode(group);
                for (var parent = row == null ? null : row.getParent(); parent instanceof DefaultMutableTreeNode node;
                     parent = node.getParent()) {
                    if (node.getUserObject() instanceof GroupNode ancestor
                            && ancestor.terminalPreferences().notifications() != null) {
                        return ancestor.terminalPreferences().notifications();
                    }
                }
                return desktop.settings().systemPreferences().sessionAttention();
            }

            @Override
            public TerminalPreferences ancestorTerminalPreferences(ServerConfigurationModel server) {
                return desktop.ancestorTerminalPreferences((ServerNode) server);
            }

            @Override
            public EffectiveConnectionSettings ancestorEffectiveSettings(ServerConfigurationModel server) {
                return desktop.ancestorEffectiveSettings((ServerNode) server);
            }

            @Override
            public EffectiveConnectionExplanation explainEffectiveSettings(ServerConfigurationModel server) {
                return desktop.explainEffectiveSettings((ServerNode) server);
            }

            @Override
            public boolean canEditTerminalVisual(GroupConfigurationModel group) {
                return desktop.isUniqueLocalGroup((GroupNode) group);
            }

            @Override
            public boolean canEditTerminalVisual(ServerConfigurationModel server) {
                return desktop.isEditableVisualProfile((ServerNode) server);
            }

            @Override
            public void openSession(JFrame frame, ServerConfigurationModel server) {
                desktop.open(frame, (ServerNode) server);
            }

            @Override
            public void openSftpTransfer(JFrame frame, ServerConfigurationModel server) {
                desktop.openSftpTransfer(frame, (ServerNode) server);
            }

            @Override
            public void reviewSshRoute(JFrame frame, ServerConfigurationModel selected) {
                if (!desktop.canLeaveEditor()) return;
                ServerNode server = (ServerNode) selected;
                var profile = server.profile();
                if (!desktop.acceptsSessions() || profile.username().isBlank()) {
                    return;
                }
                var effective = desktop.effectiveSettings(server);
                if (effective.authentication() != SavedServerAuthentication.PUBLIC_KEY || effective.privateKeyFile().isBlank()) {
                    ResizableOptionPane.showMessageDialog(frame, "Choose a private key for the destination profile first.",
                            "SSH route", JOptionPane.WARNING_MESSAGE);
                    return;
                }
                Path keyFile;
                try {
                    keyFile = Path.of(effective.privateKeyFile());
                } catch (java.nio.file.InvalidPathException invalid) {
                    ResizableOptionPane.showMessageDialog(frame, "The destination private key path is invalid.", "SSH route",
                            JOptionPane.WARNING_MESSAGE);
                    return;
                }
                BooleanSupplier currentProfile = () -> desktop.acceptsSessions() && desktop.findNode(server) != null && server.profile() == profile
                        && desktop.effectiveSettings(server).equals(effective);
                var parameters = new SshConnectionParameters(profile.host(), profile.port(), profile.username(),
                        new SshAuthentication.PublicKeyFile(keyFile, SwingSshAuthPrompt.passphrase(frame, currentProfile)),
                        SessionConnectionParameters.antiIdle(profile.antiIdleSettings()), SessionConnectionParameters.keepalive(profile.keepaliveSettings()),
                        SessionConnectionParameters.forwardingRules(profile.portForwardingRules()));
                ReviewedSshRouteDialog.show(frame, parameters, currentProfile)
                        .ifPresent(approved -> desktop.openReviewed(frame, server, approved, currentProfile));
            }

            @Override
            public void reviewKeyEnrollment(JFrame frame, ServerConfigurationModel server) {
                var profile = server.profile();
                if (profile.username().isBlank()) {
                    ResizableOptionPane.showMessageDialog(frame, "Set an SSH user on this profile first.", "SSH key enrollment",
                            JOptionPane.WARNING_MESSAGE);
                    return;
                }
                var destination = new SshKeyEnrollmentService.Destination(profile.host(), profile.port(), profile.username());
                var service = new SshKeyEnrollmentService(new ApacheMinaSshConnectionSetup(
                        keyEnrollmentClientFactory, keyEnrollmentHostKeyPolicy));
                new KeyEnrollmentDialog(frame, destination, service).show();
            }
        };
    }

    private boolean commitConfigurationDraft(JFrame frame, Object editorOwner, ConfigurationTarget target,
                                             ConfigurationDraft baseline, ConfigurationDraft candidate) {
        var base = desktop.settings();
        var node = desktop.findNode(editorOwner);
        var scope = appearanceScope(editorOwner);
        if (node != null && scope != null
                && baseline.displayAppearances().equals(base.configurationTree().displayAppearanceProfiles(scope))) {
            try {
                if (editorOwner instanceof ServerNode server && baseline instanceof ConfigurationDraft.Profile(var previous, _)
                        && candidate instanceof ConfigurationDraft.Profile(var next, var displayRows)
                        && target.sourceId().equals(server.sourceId()) && target.nodeId().equals(next.id())
                        && previous.equals(server.profile()) && desktop.isEditableVisualProfile(server)) {
                    var tree = server.persisted()
                            ? GroupEdits.replaceProfile(base.configurationTree(),
                                    new EffectiveConnectionExplanation.ProfileIdentity(target.sourceId(), target.nodeId()), previous, next)
                            : ConnectionTreeSnapshot.withImportedProfileOverlay(base.configurationTree(), server, next);
                    return desktop.commit(frame, frame, base, tree.withDisplayAppearanceProfiles(scope, displayRows), () -> {
                        server.profile(next);
                        desktop.nodeChanged(node);
                        desktop.refreshVisuals();
                        if (desktop.workspaceOwner() == server) desktop.status("SERVER: " + next.name());
                    });
                }
                if (editorOwner instanceof GroupNode group && baseline instanceof ConfigurationDraft.Group previous
                        && candidate instanceof ConfigurationDraft.Group next && desktop.isUniqueLocalGroup(group)
                        && target.nodeId().equals(group.id())
                        && previous.equals(new ConfigurationDraft.Group(group.name(), group.authenticationSettings(),
                                group.terminalPreferences(), baseline.displayAppearances()))) {
                    var tree = GroupEdits.replaceGroupSettings(base.configurationTree(), desktop.groupIdentity(group),
                            next.name(), next.authentication(), next.terminal());
                    return desktop.commit(frame, frame, base, tree.withDisplayAppearanceProfiles(scope, next.displayAppearances()), () -> {
                        group.name(next.name());
                        group.authenticationSettings(next.authentication());
                        group.terminalPreferences(next.terminal());
                        desktop.nodeChanged(node);
                        desktop.refreshVisuals();
                        if (desktop.workspaceOwner() == group) desktop.status("GROUP: " + next.name());
                    });
                }
            } catch (IllegalArgumentException failure) {
                log.debug("Configuration draft no longer matches its source");
            }
        }
        desktop.problem(frame, "Save configuration", "EDIT_STALE",
                "This configuration target changed or is unavailable. Reopen its editor before saving.");
        return false;
    }

    private DisplayAppearanceProfile.Scope appearanceScope(Object owner) {
        return switch (owner) {
            case GroupNode group -> DisplayAppearanceProfile.Scope.group(desktop.groupIdentity(group));
            case ServerNode server -> ConnectionTreeLookup.appearanceScope(server);
            case null, default -> null;
        };
    }
}
