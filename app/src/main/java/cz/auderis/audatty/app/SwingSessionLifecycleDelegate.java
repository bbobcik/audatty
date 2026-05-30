package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpSessionOperationResult;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.util.Optional;

/**
 * Provides swing session lifecycle delegate behavior for the surrounding package.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class SwingSessionLifecycleDelegate implements AppMcpSessionLifecycleService.Delegate {

    private final MainWindowFactory mainWindowFactory;
    private final JFrame frame;

    /**
     * {@inheritDoc}
     */
    @Override
    public McpSessionOperationResult open(String profileId, String clientId) {
        Optional<ServerNode> server = mainWindowFactory.findServerById(profileId);
        if (server.isEmpty()) {
            return new McpSessionOperationResult(false, "PROFILE_NOT_FOUND", "", "", profileId, "");
        }
        if (!server.get().profile.mcpAccessPreset()
                                 .allowsControl()) {
            return new McpSessionOperationResult(false, "CAPABILITY_DENIED", "", "", profileId, "");
        }
        SwingUtilities.invokeLater(() -> mainWindowFactory.openSession(frame, server.get()));
        return new McpSessionOperationResult(true, "OPEN_REQUESTED", operationId("open", profileId), "", profileId, "");
    }

    private String operationId(String action, String id) {
        return action + "-" + id + "-" + System.currentTimeMillis();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public McpSessionOperationResult close(String sessionId, String clientId) {
        Optional<ActiveSessionNode> session = mainWindowFactory.findSessionById(sessionId);
        if (session.isEmpty()) {
            return new McpSessionOperationResult(false, "SESSION_NOT_FOUND", "", sessionId, "", "");
        }
        SwingUtilities.invokeLater(() -> {
            session.get().coordinator.disconnect();
            mainWindowFactory.mcpSessionRegistry.remove(session.get().id);
            DefaultMutableTreeNode node = mainWindowFactory.findNode(session.get());
            if (node != null) {
                mainWindowFactory.treeModel.removeNodeFromParent(node);
                mainWindowFactory.refreshActionState();
            }
        });
        return new McpSessionOperationResult(true, "CLOSE_REQUESTED", operationId("close", sessionId), sessionId, "", session.get().status.connectionState()
                                                                                                                                          .name());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public McpSessionOperationResult reconnect(String sessionId, String clientId) {
        Optional<ActiveSessionNode> session = mainWindowFactory.findSessionById(sessionId);
        if (session.isEmpty()) {
            return new McpSessionOperationResult(false, "SESSION_NOT_FOUND", "", sessionId, "", "");
        }
        if (!session.get().coordinator.canReconnect()) {
            return new McpSessionOperationResult(false, "RECONNECT_UNAVAILABLE", "", sessionId, "", session.get().status.connectionState()
                                                                                                                        .name());
        }
        SwingUtilities.invokeLater(() -> session.get().coordinator.reconnect());
        return new McpSessionOperationResult(true, "RECONNECT_REQUESTED", operationId("reconnect", sessionId), sessionId, "", session.get().status.connectionState()
                                                                                                                                                  .name());
    }

    @Override
    public McpSessionOperationResult select(String sessionId, String clientId) {
        Optional<ActiveSessionNode> session = mainWindowFactory.findSessionById(sessionId);
        if (session.isEmpty()) {
            return new McpSessionOperationResult(false, "SESSION_NOT_FOUND", "", sessionId, "", "");
        }
        SwingUtilities.invokeLater(() -> {
            DefaultMutableTreeNode node = mainWindowFactory.findNode(session.get());
            if (node != null) {
                mainWindowFactory.connectionTree.setSelectionPath(new TreePath(node.getPath()));
            }
        });
        return new McpSessionOperationResult(true, "SELECT_REQUESTED", operationId("select", sessionId), sessionId, "", session.get().status.connectionState()
                                                                                                                                            .name());
    }
}
