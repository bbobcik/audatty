package cz.auderis.audatty.ssh.devjob;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class SshDevJobProtocol {
    public static final int VERSION = 2;
    private static final int MAX_FRAME = 65_536;
    private static final ObjectMapper JSON = new ObjectMapper();

    private SshDevJobProtocol() {}

    public enum Kind { READY, STARTED, STDOUT, STDERR, COMPLETED, BLOCKED, CANCELLED }

    public record Request(int version, String instanceId, String operationId,
                          String kind, String recipeId, String relativeDirectory) {}

    public record Event(int version, String instanceId, String operationId,
                        long sequence, Kind kind, String text, Integer exitStatus,
                        Long stdoutBytes, Long stderrBytes, Boolean stdoutTruncated, Boolean stderrTruncated,
                        String cause) {
        public Event(int version, String instanceId, String operationId, long sequence, Kind kind,
                     String text, Integer exitStatus) {
            this(version, instanceId, operationId, sequence, kind, text, exitStatus, null, null, null, null, null);
        }

        public boolean hasFinalCounts() {
            return stdoutBytes != null && stdoutBytes >= 0 && stderrBytes != null && stderrBytes >= 0
                    && stdoutTruncated != null && stderrTruncated != null;
        }
    }

    public static <T> T read(InputStream input, Class<T> type) throws IOException {
        var stream = new DataInputStream(input);
        int length = stream.readInt();
        if (length <= 0 || length > MAX_FRAME) {
            throw new IOException("Invalid development job frame size");
        }
        byte[] data = stream.readNBytes(length);
        if (data.length != length) {
            throw new EOFException("Incomplete development job frame");
        }
        try {
            T decoded = JSON.readValue(data, type);
            if (decoded != null) return decoded;
        } catch (IOException malformed) {
            // JSON parser messages can include child output.
        }
        throw new IOException("Invalid development job frame");
    }

    public static void write(OutputStream output, Object message) throws IOException {
        byte[] data = JSON.writeValueAsBytes(message);
        if (data.length > MAX_FRAME) throw new IOException("Development job frame too large");
        var stream = new DataOutputStream(output);
        stream.writeInt(data.length);
        stream.write(data);
        stream.flush();
    }
}
