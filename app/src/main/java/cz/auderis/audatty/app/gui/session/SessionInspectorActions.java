package cz.auderis.audatty.app.gui.session;

import cz.auderis.corusco.annotations.command.UiAction;

record SessionInspectorActions(Runnable open, Runnable review) {
    @UiAction(id = "session/inspector/open-sftp")
    void openSftp() {
        open.run();
    }

    @UiAction(id = "session/inspector/review-sftp-directory")
    void reviewSftp() {
        review.run();
    }
}
