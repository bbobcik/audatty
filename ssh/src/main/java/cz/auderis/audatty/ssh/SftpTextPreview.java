package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.util.Objects;
import java.util.function.BooleanSupplier;

import static cz.auderis.audatty.ssh.SftpCopyPlan.Reason.*;
import static cz.auderis.audatty.ssh.SftpContentFingerprint.MAX_COMPARE_BYTES;

/** Reads bounded text from one currently selected remote regular file. */
public final class SftpTextPreview {
    public record Result(String text, SftpCopyPlan.Reason reason) {
        public Result {
            if ((text == null) == (reason == null)) throw new IllegalArgumentException("Expected view text or a reason");
        }

        public static Result available(String text) { return new Result(text, null); }
        public static Result unavailable(SftpCopyPlan.Reason reason) { return new Result(null, reason); }
    }

    private final SftpFileSystem.Factory filesystems;

    SftpTextPreview(SftpFileSystem.Factory filesystems) { this.filesystems = filesystems; }

    Result read(SftpLocation file, SftpFileEntry expected, BooleanSupplier current) throws IOException {
        if (!(file.endpoint() instanceof SftpEndpoint.Remote) || !file.path().equals(expected.path()) || !current.getAsBoolean()) {
            return Result.unavailable(SOURCE_CHANGED);
        }
        if (expected.kind() != SftpFileEntry.Kind.REGULAR) return Result.unavailable(LINK_OR_SPECIAL);
        if (expected.size() > MAX_COMPARE_BYTES) return Result.unavailable(FILE_TOO_LARGE);
        try (var filesystem = filesystems.open(file.endpoint())) {
            filesystem.checkDirectory(filesystem.parent(file.path()));
            var before = filesystem.stat(file.path());
            if (!expected.matches(before) || !current.getAsBoolean()) return Result.unavailable(SOURCE_CHANGED);
            byte[] bytes = SftpContentFingerprint.readLimited(filesystem, file.path());
            if (bytes.length > MAX_COMPARE_BYTES) return Result.unavailable(FILE_TOO_LARGE);
            if (!current.getAsBoolean() || !Objects.equals(before, filesystem.stat(file.path()))) {
                return Result.unavailable(SOURCE_CHANGED);
            }
            return Result.available(SftpContentFingerprint.decodeText(bytes));
        } catch (CharacterCodingException binary) {
            return Result.unavailable(BINARY_FILE);
        } catch (SftpStagedFile.Failure changed) {
            return Result.unavailable(changed.reason);
        }
    }
}
