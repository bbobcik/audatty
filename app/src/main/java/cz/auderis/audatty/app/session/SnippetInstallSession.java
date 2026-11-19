package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.snippets.SnippetInstallPlan;
import java.util.concurrent.CompletionStage;

/** Revocable input ownership for a wizard attached to one SSH attempt. */
public interface SnippetInstallSession extends AutoCloseable {
    enum PromptReadiness { READY, UNKNOWN, BUSY }
    CompletionStage<CommandReceipt.WriteDisposition> submit(SnippetInstallPlan.Key key, SnippetInstallPlan.Phase phase,
                                                          String command, boolean unknownPromptAcknowledged);
    PromptReadiness promptReadiness();
    boolean readyToSubmit();
    void invalidate();
    boolean isCurrent();
    @Override void close();
}
