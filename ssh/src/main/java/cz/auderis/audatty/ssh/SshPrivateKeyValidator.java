package cz.auderis.audatty.ssh;

import org.apache.sshd.common.NamedResource;
import org.apache.sshd.common.config.keys.FilePasswordProvider;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.apache.sshd.putty.PuttyKeyUtils;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Provides ssh private key validator behavior for SSH transport code.
 */

@Slf4j
public final class SshPrivateKeyValidator {

    /**
     * Validates the validate input before it is used.
     */
    public SshPrivateKeyValidationResult validate(Path path) {
        log.trace("Validating SSH private key path={}", path);
        try {
            List<KeyPair> loaded = loadKeyPairs(path);
            log.info("SSH private key validation succeeded path={} identityCount={}", path, loaded.size());
            return SshPrivateKeyValidationResult.valid("Loaded " + loaded.size() + " private key identity from " + path);
        } catch (IOException exception) {
            log.warn("SSH private key validation failed path={}", path, exception);
            return SshPrivateKeyValidationResult.invalid(exception.getMessage());
        }
    }

    /**
     * Handles the load key pairs operation.
     */
    public List<KeyPair> loadKeyPairs(Path path) throws IOException {
        log.trace("Loading SSH private key identities path={}", path);
        if (path == null) {
            throw new IOException("Private key file is not selected");
        }
        if (!Files.isRegularFile(path)) {
            throw new IOException("Private key file does not exist: " + path);
        }
        if (!Files.isReadable(path)) {
            throw new IOException("Private key file is not readable: " + path);
        }
        if (path.getFileName()
                .toString()
                .toLowerCase(java.util.Locale.ROOT)
                .endsWith(".ppk")) {
            return loadPuttyKeyPairs(path);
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
                throw new IOException("No private key identities found in " + path);
            }
            log.debug("OpenSSH private key identities loaded path={} identityCount={}", path, loaded.size());
            return List.copyOf(loaded);
        } catch (IOException | GeneralSecurityException | RuntimeException exception) {
            throw new IOException("Unable to read private key");
        }
    }

    KeyPair loadSelectedKey(Path path) throws IOException {
        List<KeyPair> identities = loadKeyPairs(path);
        KeyPair selected = identities.getFirst();
        if (identities.size() != 1 || selected.getPublic() == null || selected.getPrivate() == null) {
            throw new SshAuthenticationException("The selected private key file must contain exactly one usable identity");
        }
        return selected;
    }

    /**
     * Loads the load putty key pairs state into the current view.
     */
    private List<KeyPair> loadPuttyKeyPairs(Path path) throws IOException {
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            Collection<KeyPair> identities = PuttyKeyUtils.DEFAULT_INSTANCE.loadKeyPairs(
                    null,
                    NamedResource.ofName(path.toString()),
                    FilePasswordProvider.EMPTY,
                    lines);
            if (identities.isEmpty()) {
                throw new IOException("No PuTTY private key identities found in " + path);
            }
            log.debug("PuTTY private key identities loaded path={} identityCount={}", path, identities.size());
            return List.copyOf(identities);
        } catch (IOException | GeneralSecurityException | RuntimeException exception) {
            throw new IOException("Unable to read private key as PuTTY PPK");
        }
    }

    /**
     * Handles the require valid operation.
     */
    public void requireValid(Path path) throws IOException {
        loadKeyPairs(path);
    }
}
