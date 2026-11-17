package cz.auderis.audatty.ssh;

import org.apache.sshd.common.util.buffer.ByteArrayBuffer;
import org.apache.sshd.sftp.client.RawSftpClient;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.impl.DefaultCloseableHandle;
import org.apache.sshd.sftp.client.impl.SftpResponse;
import org.apache.sshd.sftp.client.impl.SftpStatus;
import org.apache.sshd.sftp.common.SftpException;
import org.apache.sshd.sftp.common.extensions.Supported2Parser;
import org.apache.sshd.sftp.common.extensions.SupportedParser;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import static org.apache.sshd.sftp.common.SftpConstants.*;

/** Opens and validates a regular-file handle before data can be read from it. */
final class SftpReadHandle extends InputStream {
    private final SftpClient client;
    private final SftpClient.CloseableHandle handle;
    private long offset;

    private SftpReadHandle(SftpClient client, SftpClient.CloseableHandle handle) {
        this.client = client;
        this.handle = handle;
    }

    static InputStream open(SftpClient client, String path) throws IOException {
        var before = client.lstat(path);
        if (!before.isRegularFile()) throw changed();
        var handle = client.getVersion() >= 5 && client instanceof RawSftpClient raw && supportsNoFollow(client)
                ? openNoFollow(client, raw, path) : client.open(path, SftpClient.OpenMode.Read);
        try {
            if (!sameRegular(before, client.stat(handle)) || !sameRegular(before, client.lstat(path))
                    || !path.equals(client.canonicalPath(path))) {
                throw changed();
            }
            return new SftpReadHandle(client, handle);
        } catch (IOException | RuntimeException failure) {
            try {
                handle.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private static boolean sameRegular(SftpClient.Attributes first, SftpClient.Attributes second) {
        return second.isRegularFile()
                && compatible(first.getFlags().contains(SftpClient.Attribute.Size),
                second.getFlags().contains(SftpClient.Attribute.Size), first.getSize(), second.getSize())
                && (first.getModifyTime() == null || second.getModifyTime() == null
                || first.getModifyTime().equals(second.getModifyTime()));
    }

    private static boolean compatible(boolean firstKnown, boolean secondKnown, long first, long second) {
        return !firstKnown || !secondKnown || first == second;
    }

    private static boolean supportsNoFollow(SftpClient client) {
        var extensions = client.getServerExtensions();
        byte[] supported2 = extensions.get("supported2");
        if (supported2 != null) {
            return (Supported2Parser.INSTANCE.parse(supported2, 0, supported2.length).supportedOpenFlags
                    & SSH_FXF_NOFOLLOW) != 0;
        }
        byte[] supported = extensions.get("supported");
        return supported != null && (SupportedParser.INSTANCE.parse(supported, 0, supported.length).supportedOpenFlags
                & SSH_FXF_NOFOLLOW) != 0;
    }

    private static SftpClient.CloseableHandle openNoFollow(SftpClient client, RawSftpClient raw, String path)
            throws IOException {
        var payload = new ByteArrayBuffer();
        payload.putString(path, client.getNameDecodingCharset());
        payload.putInt(ACE4_READ_DATA | ACE4_READ_ATTRIBUTES);
        payload.putInt(SSH_FXF_OPEN_EXISTING | SSH_FXF_NOFOLLOW);
        payload.putInt(0);
        payload.putByte((byte) SSH_FILEXFER_TYPE_UNKNOWN);
        int command = SSH_FXP_OPEN;
        var response = SftpResponse.parse(command, raw.receive(raw.send(command, payload)));
        if (response.getType() == SSH_FXP_HANDLE) {
            return new DefaultCloseableHandle(client, path, response.getBuffer().getBytes());
        }
        if (response.getType() == SSH_FXP_STATUS) {
            throw new SftpException(SftpStatus.parse(response).getStatusCode(), "SFTP no-follow open failed");
        }
        throw new IOException("Unexpected response to SFTP no-follow open");
    }

    private static SftpStagedFile.Failure changed() {
        return new SftpStagedFile.Failure(SftpCopyPlan.Reason.SOURCE_CHANGED);
    }

    @Override public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : Byte.toUnsignedInt(one[0]);
    }

    @Override public int read(byte[] buffer, int start, int length) throws IOException {
        Objects.checkFromIndexSize(start, length, buffer.length);
        if (length == 0) return 0;
        int count = client.read(handle, offset, buffer, start, Math.min(32 * 1024, length));
        if (count > 0) offset += count;
        return count;
    }

    @Override public void close() throws IOException { handle.close(); }
}
