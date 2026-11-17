package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.corusco.annotations.command.UiAction;

/**
 * Annotated diagnostics dialog action owner used to generate Corusco command metadata.
 */
final class DiagnosticsDialogActions {

    private final Runnable refresh;
    private final Runnable showDetails;
    private final Runnable close;

    DiagnosticsDialogActions(Runnable refresh, Runnable showDetails, Runnable close) {
        this.refresh = refresh;
        this.showDetails = showDetails;
        this.close = close;
    }

    @UiAction(id = "diagnostics/log/refresh")
    void refresh() {
        refresh.run();
    }

    @UiAction(id = "diagnostics/log/details")
    void showDetails() {
        showDetails.run();
    }

    @UiAction(id = "diagnostics/log/close")
    void close() {
        close.run();
    }

}
