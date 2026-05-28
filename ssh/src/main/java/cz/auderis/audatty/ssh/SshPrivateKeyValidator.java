package cz.auderis.audatty.ssh;

import org.apache.sshd.common.NamedResource;
import org.apache.sshd.common.config.keys.FilePasswordProvider;
import org.apache.sshd.common.util.security.SecurityUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;

public final class SshPrivateKeyValidator {

    public SshPrivateKeyValidationResult validate(Path path) {
        if (path == null) {
            return SshPrivateKeyValidationResult.invalid("Private key file is not selected");
        }
        if (!Files.isRegularFile(path)) {
            return SshPrivateKeyValidationResult.invalid("Private key file does not exist: " + path);
        }
        if (!Files.isReadable(path)) {
            return SshPrivateKeyValidationResult.invalid("Private key file is not readable: " + path);
        }
        try (InputStream input = Files.newInputStream(path)) {
            Iterable<KeyPair> identities = SecurityUtils.loadKeyPairIdentities(
                    null,
                    NamedResource.ofName(path.toString()),
                    input,
                    FilePasswordProvider.EMPTY);
            List<KeyPair> loaded = new ArrayList<>();
            identities.forEach(loaded::add);
            if (loaded.isEmpty()) {
                return SshPrivateKeyValidationResult.invalid("No private key identities found in " + path);
            }
            return SshPrivateKeyValidationResult.valid("Loaded " + loaded.size() + " private key identity from " + path);
        } catch (IOException | GeneralSecurityException | RuntimeException exception) {
            return SshPrivateKeyValidationResult.invalid("Unable to read private key " + path + ": " + exception.getMessage());
        }
    }

    public void requireValid(Path path) throws IOException {
        SshPrivateKeyValidationResult result = validate(path);
        if (!result.valid()) {
            throw new IOException(result.message());
        }
    }
}
