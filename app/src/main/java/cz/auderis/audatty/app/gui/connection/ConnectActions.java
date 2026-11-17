package cz.auderis.audatty.app.gui.connection;

import cz.auderis.corusco.annotations.command.UiAction;

record ConnectActions(Runnable connectAction, Runnable checkAction, Runnable cancelAction) {
    @UiAction(id = "connection/ad-hoc/connect")
    void connect() {
        connectAction.run();
    }

    @UiAction(id = "connection/ad-hoc/validate-key")
    void validateKey() {
        checkAction.run();
    }

    @UiAction(id = "connection/ad-hoc/cancel")
    void cancel() {
        cancelAction.run();
    }
}
