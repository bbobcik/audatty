package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.CommandReceipt;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Session-local terminal input target used by MCP control tools.
 */
interface McpTerminalInputTarget {

    /**
     * Sends text through the normal terminal input path without exposing the text to logs.
     */
    boolean sendMcpText(String text, BooleanSupplier permitted);

    default boolean sendMcpPaste(String text, BooleanSupplier permitted) {
        return false;
    }

    default BooleanSupplier captureStagedCommandGuard() {
        return () -> false;
    }

    default boolean submitMcpCommand(String text, String operationId, BooleanSupplier permitted) {
        return false;
    }

    default boolean submitMcpCommand(String text, String operationId, BooleanSupplier permitted,
                                     CommandReceipt receipt) {
        boolean queued = submitMcpCommand(text, operationId, permitted);
        if (queued) receipt.enteringWrite();
        receipt.written(queued ? CommandReceipt.WriteDisposition.SENT : CommandReceipt.WriteDisposition.NOT_SENT);
        return queued;
    }

    /**
     * Sends normalized key names through the normal terminal input path.
     */
    boolean sendMcpKeys(List<String> keyNames, BooleanSupplier permitted);
}
