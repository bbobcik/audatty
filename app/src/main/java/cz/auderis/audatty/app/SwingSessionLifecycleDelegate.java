package cz.auderis.audatty.app;

import cz.auderis.audatty.app.mcp.AppMcpSessionLifecycleService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

/** Runs authorized lifecycle work on the Swing event thread. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class SwingSessionLifecycleDelegate implements AppMcpSessionLifecycleService.Delegate {

    private final SessionWorkspace workspace;
    private final BooleanSupplier acceptsSessions;
    private final BiConsumer<String, BooleanSupplier> open;
    private final BiConsumer<ActiveSessionNode, BooleanSupplier> reconnect;
    private final Runnable refresh;

    @Override
    public void run(AppMcpSessionLifecycleService.Action action, String profileId, String sessionId, BooleanSupplier permitted) {
        if (!acceptsSessions.getAsBoolean() || !permitted.getAsBoolean()) {
            return;
        }
        if (action == AppMcpSessionLifecycleService.Action.OPEN) {
            open.accept(profileId, permitted);
            return;
        }
        workspace.findSession(sessionId).ifPresent(session -> {
            switch (action) {
                case CLOSE -> { workspace.retire(session); refresh.run(); }
                case RECONNECT -> reconnect.accept(session, permitted);
                case SELECT -> workspace.activate(session, false);
                case OPEN -> throw new IllegalStateException("Open requires a saved profile");
            }
        });
    }
}
