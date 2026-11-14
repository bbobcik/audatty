package cz.auderis.audatty.app;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import javax.swing.JFrame;
import javax.swing.tree.TreePath;
import java.util.function.BooleanSupplier;

/** Runs authorized lifecycle work on the Swing event thread. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class SwingSessionLifecycleDelegate implements AppMcpSessionLifecycleService.Delegate {

    private final MainWindowFactory mainWindowFactory;
    private final JFrame frame;

    @Override
    public void run(AppMcpSessionLifecycleService.Action action, String profileId, String sessionId, BooleanSupplier permitted) {
        if (!mainWindowFactory.acceptsSessionRequests() || !permitted.getAsBoolean()) {
            return;
        }
        if (action == AppMcpSessionLifecycleService.Action.OPEN) {
            mainWindowFactory.findServerById(profileId).ifPresent(server -> mainWindowFactory.openSession(frame, server, permitted));
            return;
        }
        mainWindowFactory.findSessionById(sessionId).ifPresent(session -> {
            switch (action) {
                case CLOSE -> mainWindowFactory.closeSession(session);
                case RECONNECT -> mainWindowFactory.reconnectSession(session, permitted);
                case SELECT -> {
                    var node = mainWindowFactory.findNode(session);
                    if (node != null) {
                        mainWindowFactory.connectionTree.setSelectionPath(new TreePath(node.getPath()));
                    }
                }
                case OPEN -> throw new IllegalStateException("Open requires a saved profile");
            }
        });
    }
}
