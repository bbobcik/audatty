package cz.auderis.audatty.app;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.win32.StdCallLibrary;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Adds Windows user-account protection outside the PIN-encrypted vault. */
final class WindowsVaultProtection {
    private static final int MAGIC = 0x41545731; // ATW1
    private static final int UI_FORBIDDEN = 1;
    private static final int MAX_BLOB_BYTES = 1024 * 1024;

    private WindowsVaultProtection() {}

    static byte[] wrap(byte[] encrypted) throws IOException {
        if (!Platform.isWindows()) return encrypted;
        byte[] wrapped = process(encrypted, true);
        return ByteBuffer.allocate(Integer.BYTES + wrapped.length).putInt(MAGIC).put(wrapped).array();
    }

    static byte[] unwrap(byte[] file) throws IOException {
        var data = ByteBuffer.wrap(file);
        if (data.remaining() < Integer.BYTES || data.getInt() != MAGIC) return file;
        if (!Platform.isWindows()) throw new IOException("Open this vault with its original Windows user account.");
        byte[] encrypted = new byte[data.remaining()];
        data.get(encrypted);
        return process(encrypted, false);
    }

    private static byte[] process(byte[] bytes, boolean protect) throws IOException {
        if (bytes.length < 1 || bytes.length > MAX_BLOB_BYTES) throw new IOException("The Windows vault file is invalid.");
        try (var data = new Memory(bytes.length)) {
            data.write(0, bytes, 0, bytes.length);
            var input = new Blob();
            input.size = bytes.length;
            input.data = data;
            var result = new Blob();
            boolean success = protect ? Api.CRYPT.CryptProtectData(input, null, null, null, null, UI_FORBIDDEN, result)
                    : Api.CRYPT.CryptUnprotectData(input, null, null, null, null, UI_FORBIDDEN, result);
            try {
                if (!success || result.data == null || result.size <= 0 || result.size > MAX_BLOB_BYTES) {
                    if (protect) throw new IOException("Windows could not protect the vault for this account.");
                    throw new IOException("The vault file is damaged or belongs to another Windows user account.");
                }
                return result.data.getByteArray(0, result.size);
            } finally {
                if (result.data != null) Api.KERNEL.LocalFree(result.data);
            }
        } catch (LinkageError | RuntimeException unavailable) {
            throw new IOException("Windows account protection is unavailable.");
        }
    }

    @Structure.FieldOrder({"size", "data"})
    public static final class Blob extends Structure {
        public int size;
        public Pointer data;
    }

    public interface CryptApi extends StdCallLibrary {
        boolean CryptProtectData(Blob input, Pointer description, Pointer entropy, Pointer reserved,
                                 Pointer prompt, int flags, Blob output);
        boolean CryptUnprotectData(Blob input, Pointer description, Pointer entropy, Pointer reserved,
                                   Pointer prompt, int flags, Blob output);
    }

    public interface KernelApi extends StdCallLibrary {
        Pointer LocalFree(Pointer memory);
    }

    private static final class Api {
        private static final CryptApi CRYPT = Native.load("Crypt32", CryptApi.class);
        private static final KernelApi KERNEL = Native.load("Kernel32", KernelApi.class);
    }
}
