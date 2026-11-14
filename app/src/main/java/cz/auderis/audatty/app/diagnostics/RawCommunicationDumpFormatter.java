package cz.auderis.audatty.app.diagnostics;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Formats raw communication packets as timestamped hex and printable byte dumps.
 */
public final class RawCommunicationDumpFormatter {

    private static final int BYTES_PER_ROW = 16;
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();
    private static final DateTimeFormatter TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private final ZoneId zoneId;

    /**
     * Creates a formatter using the system default time zone.
     */
    public RawCommunicationDumpFormatter() {
        this(ZoneId.systemDefault());
    }

    /**
     * Creates a formatter using the supplied time zone.
     */
    public RawCommunicationDumpFormatter(ZoneId zoneId) {
        this.zoneId = zoneId == null ? ZoneId.systemDefault() : zoneId;
    }

    /**
     * Formats one packet including its header and all byte rows.
     */
    public String format(RawCommunicationPacket packet) {
        final StringBuilder builder = new StringBuilder();
        final java.time.ZonedDateTime zonedTimestamp = packet.timestamp()
                                                             .atZone(zoneId);
        final String timestamp = TIMESTAMP_FORMATTER.format(zonedTimestamp);
        final RawCommunicationPacketKind kind = packet.kind();
        final String label = kind.label();
        builder.append(label)
               .append(" [")
               .append(timestamp)
               .append("]")
               .append(System.lineSeparator());
        final byte[] bytes = packet.bytes();
        appendRows(builder, bytes);
        return builder.toString();
    }

    private void appendRows(StringBuilder builder, byte[] bytes) {
        for (int offset = 0; offset < bytes.length; offset += BYTES_PER_ROW) {
            final int rowLength = Math.min(BYTES_PER_ROW, bytes.length - offset);
            appendHexRow(builder, bytes, offset, rowLength);
            builder.append("    |    ");
            appendPrintableRow(builder, bytes, offset, rowLength);
            builder.append(System.lineSeparator());
        }
    }

    private void appendHexRow(StringBuilder builder, byte[] bytes, int offset, int rowLength) {
        for (int index = 0; index < BYTES_PER_ROW; index++) {
            if (index < rowLength) {
                final int unsignedByte = bytes[offset + index] & 0xFF;
                builder.append(HEX[unsignedByte >>> 4]).append(HEX[unsignedByte & 15]);
            } else {
                builder.append("  ");
            }
            if (index < BYTES_PER_ROW - 1) {
                builder.append(' ');
                if (index == 3 || index == 7 || index == 11) {
                    builder.append(' ');
                }
            }
        }
    }

    private void appendPrintableRow(StringBuilder builder, byte[] bytes, int offset, int rowLength) {
        for (int index = 0; index < rowLength; index++) {
            if (index > 0 && index % 4 == 0) {
                builder.append(' ');
            }
            final int unsignedByte = bytes[offset + index] & 0xFF;
            if (unsignedByte >= 0x20 && unsignedByte <= 0x7E) {
                builder.append((char) unsignedByte);
            } else {
                builder.append('.');
            }
        }
    }
}
