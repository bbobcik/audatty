package cz.auderis.audatty.app.session;

import java.time.Instant;

/** Receives the lifecycle of a command accepted for a session write. */
public interface CommandReceipt {
    enum WriteDisposition { NOT_SENT, SENT, OUTCOME_UNKNOWN }

    void enteringWrite();
    void written(WriteDisposition disposition);
    void started();
    void completed(int status, Instant at);
}
