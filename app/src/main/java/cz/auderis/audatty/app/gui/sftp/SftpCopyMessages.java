package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.SftpCopyPlan.Reason;

final class SftpCopyMessages {
    private SftpCopyMessages() {}

    static String advice(Reason reason) {
        return switch (reason) {
            case LINK_OR_SPECIAL -> "The selection includes a link or special file. Copy a regular file or directory.";
            case UNSAFE_NAME -> "This name is unsafe for the destination. Rename the source item or choose another destination.";
            case TYPE_CONFLICT -> "A different entry type occupies this path. Choose another destination.";
            case SAME_LOCATION -> "The source and destination overlap. Choose a different destination directory.";
            case NAME_COLLISION -> "Two names resolve to the same destination. Rename an item or copy it separately.";
            case SOURCE_CHANGED -> "The source changed. Prepare and review the copy again.";
            case DESTINATION_CHANGED -> "The destination changed. Prepare and review the copy again.";
            case UNAVAILABLE -> "An endpoint or file is unavailable. Check connection and permissions, then retry.";
            case FILE_TOO_LARGE -> "This file exceeds the 256 KiB comparison limit. Compare it in an external viewer.";
            case BINARY_FILE -> "This file is binary or uses another encoding. Compare it in an external viewer.";
            case ACCESS_SETTINGS -> "The destination could not apply or preserve the required permissions. Check account access or choose another directory.";
            case PUBLICATION_UNSUPPORTED -> "The destination cannot safely publish this copy. Choose a compatible filesystem or SFTP server.";
            case COPY_FAILED -> "The copy failed. Check the connection and destination permissions, then retry the affected items.";
            case CLEANUP_FAILED -> "A temporary SFTP file may remain. Reconnect and check the destination for .audatty-sftp-*.part files.";
            case CANCELLED -> "Copy cancelled. Retry to review the remaining items.";
            case USER_SKIP -> "Skipped during review.";
        };
    }
}
