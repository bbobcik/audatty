package cz.auderis.audatty.app;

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

    /**
     * Sends normalized key names through the normal terminal input path.
     */
    boolean sendMcpKeys(List<String> keyNames, BooleanSupplier permitted);
}
