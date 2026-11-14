package cz.auderis.audatty.settings.inventory;

import java.io.IOException;

/** Contains only a predefined diagnostic and, for a row failure, its one-based position. */
public final class FileInventoryException extends IOException {
    public enum Reason {
        SOURCE_UNREADABLE("The inventory file could not be read. Check its location and read permissions, then select Refresh."),
        TOO_LARGE("The inventory file exceeds 4 MiB. Reduce its size, then select Refresh."),
        TOO_MANY_ROWS("The inventory file exceeds 10,000 profiles. Reduce the number of profiles, then select Refresh."),
        INVALID_JSON("The inventory file is not valid UTF-8 JSON. Correct the file, then select Refresh."),
        INVALID_SCHEMA("The inventory requires schema version 1 and a profile list. Correct the file, then select Refresh."),
        UNKNOWN_FIELD("The inventory contains an unsupported field. Remove the field, then select Refresh."),
        INVALID_ROW("An inventory profile contains invalid connection fields. Check its ID, name, host, port and account, then select Refresh."),
        DUPLICATE_ID("An inventory profile repeats an earlier ID. Assign a unique ID, then select Refresh."),
        CACHE_UNREADABLE("The inventory cache could not be loaded. Check profile directory access and select Refresh to rebuild the cache."),
        CACHE_WRITE_FAILED("The inventory cache could not be saved. Check profile directory access and available disk space, then select Refresh.");

        private final String message;

        Reason(String message) {
            this.message = message;
        }
    }

    private final Reason reason;
    private final int rowNumber;

    FileInventoryException(Reason reason) {
        this(reason, 0);
    }

    FileInventoryException(Reason reason, int rowNumber) {
        super(rowNumber == 0 ? reason.message : "Inventory row " + rowNumber + ". " + reason.message);
        this.reason = reason;
        this.rowNumber = rowNumber;
    }

    public Reason reason() {
        return reason;
    }

    public int rowNumber() {
        return rowNumber;
    }
}
