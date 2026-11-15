package cz.auderis.audatty.app;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.BufferUnderflowException;
import java.nio.channels.Channels;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Local user-unlocked vault. Settings only carry the labels and their opaque IDs. */
final class SensitiveTextVault {
    private static final int MAGIC = 0x41545631; // ATV1, which fixes the KDF and encoding below
    private static final int ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int NONCE_BYTES = 12;
    private static final int HEADER_BYTES = Integer.BYTES + SALT_BYTES + NONCE_BYTES;
    private static final int MAX_FILE_BYTES = 1024 * 1024;
    private static final int MAX_ENTRIES = 128;
    private static final int MAX_VALUE_LENGTH = 2048;
    private static final int MAX_ID_LENGTH = 128;

    private final Path file;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, char[]> values = new HashMap<>();
    private byte[] key;
    private byte[] salt;
    private byte[] diskVersion;

    SensitiveTextVault(Path file) {
        this.file = file;
    }

    synchronized boolean exists() { return Files.exists(file, NOFOLLOW_LINKS); }

    synchronized boolean isUnlocked() { return key != null; }

    static final String PIN_LENGTH_DESCRIPTION = "2 to 32 digits";

    static boolean validPin(char[] pin) {
        if (pin.length < 2 || pin.length > 32) return false;
        for (char digit : pin) if (digit < '0' || digit > '9') return false;
        return true;
    }

    synchronized void open(char[] pin, boolean create) throws IOException {
        if (isUnlocked()) return;
        if (!validPin(pin)) throw new IOException("Use a PIN of " + PIN_LENGTH_DESCRIPTION + ".");
        if (create == exists()) throw new IOException("The vault changed. Open the prompt again.");
        byte[] nextSalt = new byte[SALT_BYTES];
        byte[] nextKey = null;
        try {
            if (create) {
                random.nextBytes(nextSalt);
                nextKey = derive(pin, nextSalt);
                diskVersion = write(Map.of(), nextKey, nextSalt, null);
            } else {
                byte[] diskData = read();
                byte[] data = WindowsVaultProtection.unwrap(diskData);
                ByteBuffer header = ByteBuffer.wrap(data);
                if (data.length < HEADER_BYTES + 16 || header.getInt() != MAGIC) {
                    throw new IOException("This vault file has an unsupported format.");
                }
                header.get(nextSalt);
                nextKey = derive(pin, nextSalt);
                values.putAll(decrypt(data, nextKey));
                diskVersion = digest(diskData);
            }
            key = nextKey;
            nextKey = null;
            salt = nextSalt;
        } catch (AEADBadTagException rejected) {
            throw new IOException("The PIN is incorrect or the vault file is damaged.");
        } catch (GeneralSecurityException unavailable) {
            throw new IOException("The vault encryption is unavailable.");
        } finally {
            wipe(nextKey);
        }
    }

    synchronized boolean contains(String id) { return isUnlocked() && values.containsKey(id); }

    synchronized Optional<char[]> recall(String id) {
        return isUnlocked() ? Optional.ofNullable(values.get(id)).map(char[]::clone) : Optional.empty();
    }

    synchronized void save(String id, char[] value) throws IOException {
        requireOpen();
        if (id.isBlank() || id.length() > MAX_ID_LENGTH || value.length == 0 || value.length > MAX_VALUE_LENGTH) {
            throw new IOException("Enter a value of 1 to 2,048 characters under a valid label.");
        }
        if (!values.containsKey(id) && values.size() == MAX_ENTRIES) throw new IOException("The vault is full.");
        var candidate = new HashMap<>(values);
        candidate.put(id, value);
        diskVersion = write(candidate, key, salt, diskVersion);
        wipe(values.put(id, value.clone()));
    }

    synchronized void forget(String id) throws IOException {
        requireOpen();
        if (!values.containsKey(id)) return;
        var candidate = new HashMap<>(values);
        candidate.remove(id);
        diskVersion = write(candidate, key, salt, diskVersion);
        wipe(values.remove(id));
    }

    synchronized void lock() {
        values.values().forEach(SensitiveTextVault::wipe);
        values.clear();
        wipe(key);
        key = null;
        salt = null;
        diskVersion = null;
    }

    private void requireOpen() throws IOException {
        if (!isUnlocked()) throw new IOException("Unlock the vault and try again.");
    }

    private byte[] read() throws IOException {
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw new IOException("The vault file must be a regular local file.");
        try (var input = Channels.newInputStream(Files.newByteChannel(file, Set.of(StandardOpenOption.READ, NOFOLLOW_LINKS)))) {
            byte[] data = input.readNBytes(MAX_FILE_BYTES + 1);
            if (data.length > MAX_FILE_BYTES) throw new IOException("The vault file is too large.");
            return data;
        }
    }

    private byte[] write(Map<String, char[]> entries, byte[] keyBytes, byte[] fileSalt, byte[] expected) throws IOException {
        if (expected == null ? exists() : !MessageDigest.isEqual(expected, digest(read()))) {
            throw new IOException("The vault file changed. Lock it and unlock the current version.");
        }
        byte[] body = encode(entries);
        byte[] data;
        try {
            var header = ByteBuffer.allocate(HEADER_BYTES);
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            header.putInt(MAGIC).put(fileSalt).put(nonce);
            var cipher = cipher(Cipher.ENCRYPT_MODE, keyBytes, nonce);
            cipher.updateAAD(header.array());
            byte[] ciphertext = cipher.doFinal(body);
            data = ByteBuffer.allocate(HEADER_BYTES + ciphertext.length).put(header.array()).put(ciphertext).array();
        } catch (GeneralSecurityException failure) {
            throw new IOException("The vault could not be encrypted.");
        } finally {
            wipe(body);
        }
        data = WindowsVaultProtection.wrap(data);
        Path parent = file.getParent();
        if (!Files.isDirectory(parent, NOFOLLOW_LINKS)) throw new IOException("The Audatty profile folder is unavailable.");
        Path temp = Files.createTempFile(parent, ".audatty-vault-", ".tmp", privateFileAttribute(parent));
        try {
            try (var channel = java.nio.channels.FileChannel.open(temp, StandardOpenOption.WRITE, NOFOLLOW_LINKS)) {
                ByteBuffer buffer = ByteBuffer.wrap(data);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        return digest(data);
    }

    private static FileAttribute<?> privateFileAttribute(Path parent) throws IOException {
        if (Files.getFileAttributeView(parent, PosixFileAttributeView.class, NOFOLLOW_LINKS) != null) {
            return PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));
        }
        if (Files.getFileAttributeView(parent, AclFileAttributeView.class, NOFOLLOW_LINKS) != null) {
            var owner = parent.getFileSystem().getUserPrincipalLookupService()
                    .lookupPrincipalByName(System.getProperty("user.name"));
            var acl = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(owner)
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build();
            return new FileAttribute<List<AclEntry>>() {
                @Override public String name() { return "acl:acl"; }
                @Override public List<AclEntry> value() { return List.of(acl); }
            };
        }
        throw new IOException("The vault needs a filesystem that supports private files.");
    }

    private static byte[] derive(char[] pin, byte[] salt) throws GeneralSecurityException {
        var spec = new PBEKeySpec(pin, salt, ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static Cipher cipher(int mode, byte[] keyBytes, byte[] nonce) throws GeneralSecurityException {
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(128, nonce));
        return cipher;
    }

    private static Map<String, char[]> decrypt(byte[] data, byte[] keyBytes) throws GeneralSecurityException, IOException {
        byte[] nonce = Arrays.copyOfRange(data, HEADER_BYTES - NONCE_BYTES, HEADER_BYTES);
        var cipher = cipher(Cipher.DECRYPT_MODE, keyBytes, nonce);
        cipher.updateAAD(data, 0, HEADER_BYTES);
        byte[] plaintext = cipher.doFinal(data, HEADER_BYTES, data.length - HEADER_BYTES);
        try {
            return decode(plaintext);
        } finally {
            wipe(plaintext);
        }
    }

    private static byte[] encode(Map<String, char[]> entries) {
        int size = Integer.BYTES;
        for (var entry : entries.entrySet()) size += 2 * Integer.BYTES + 2 * (entry.getKey().length() + entry.getValue().length);
        var data = ByteBuffer.allocate(size).putInt(entries.size());
        for (var entry : entries.entrySet()) {
            data.putInt(entry.getKey().length());
            for (int i = 0; i < entry.getKey().length(); i++) data.putChar(entry.getKey().charAt(i));
            data.putInt(entry.getValue().length);
            for (char character : entry.getValue()) data.putChar(character);
        }
        return data.array();
    }

    private static Map<String, char[]> decode(byte[] plaintext) throws IOException {
        var data = ByteBuffer.wrap(plaintext);
        var decoded = new HashMap<String, char[]>();
        boolean valid = false;
        try {
            int count = data.getInt();
            if (count < 0 || count > MAX_ENTRIES) throw new IOException("The vault entries have an invalid format.");
            for (int index = 0; index < count; index++) {
                String id = new String(readChars(data, MAX_ID_LENGTH));
                if (id.isBlank() || decoded.containsKey(id)) throw new IOException("The vault labels have an invalid format.");
                decoded.put(id, readChars(data, MAX_VALUE_LENGTH));
            }
            if (data.hasRemaining()) throw new IOException("The vault entries have an invalid format.");
            valid = true;
            return decoded;
        } catch (BufferUnderflowException failure) {
            throw new IOException("The vault entries are incomplete.");
        } finally {
            if (!valid) decoded.values().forEach(SensitiveTextVault::wipe);
        }
    }

    private static char[] readChars(ByteBuffer data, int limit) throws IOException {
        int length = data.getInt();
        if (length < 1 || length > limit || data.remaining() / 2 < length) throw new IOException("A vault entry has an invalid length.");
        char[] chars = new char[length];
        for (int index = 0; index < length; index++) chars[index] = data.getChar();
        return chars;
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("SHA-256 unavailable", failure);
        }
    }

    private static void wipe(char[] value) { if (value != null) Arrays.fill(value, '\0'); }
    private static void wipe(byte[] value) { if (value != null) Arrays.fill(value, (byte) 0); }
}
