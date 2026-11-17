package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.app.logging.InternalLogLevel;
import cz.auderis.audatty.app.logging.InternalLogRecord;
import cz.auderis.corusco.annotations.table.Column;
import cz.auderis.corusco.annotations.table.CoruscoTable;

/**
 * Annotated diagnostics log row used to generate Corusco table metadata.
 */
@CoruscoTable(id = "diagnostics/log-records")
record DiagnosticsLogRecordRow(
        InternalLogRecord record,
        @Column(width = 170, order = 0)
        String time,
        @Column(width = 90, order = 1)
        InternalLogLevel level,
        @Column(width = 700, order = 2)
        String message
) {

    boolean hasStackTrace() {
        return !record.throwableText()
                      .isBlank();
    }

}
