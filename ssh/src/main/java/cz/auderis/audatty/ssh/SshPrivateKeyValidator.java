package cz.auderis.audatty.ssh;

import org.apache.sshd.common.NamedResource;
import org.apache.sshd.common.config.keys.FilePasswordProvider;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.OpenSshCertificate;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.session.SessionContext;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.apache.sshd.putty.PuttyKeyUtils;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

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
            var request = new KeyPassphrase(null, null, path);
            List<KeyPair> loaded = loadKeyPairs(path, request);
            if (loaded.size() != 1) {
                return SshPrivateKeyValidationResult.invalid("Select a private key file with exactly one identity");
            }
            log.info("SSH private key validation succeeded path={} identityCount={}", path, loaded.size());
            return SshPrivateKeyValidationResult.valid("Loaded " + loaded.size() + " private key identity from " + path);
        } catch (PassphraseRequired required) {
            return SshPrivateKeyValidationResult.encrypted();
        } catch (IOException exception) {
            log.warn("SSH private key validation failed path={}", path, exception);
            return SshPrivateKeyValidationResult.invalid(exception.getMessage());
        }
    }

    /**
     * Handles the load key pairs operation.
     */
    public List<KeyPair> loadKeyPairs(Path path) throws IOException {
        return loadKeyPairs(path, FilePasswordProvider.EMPTY);
    }

    private List<KeyPair> loadKeyPairs(Path path, FilePasswordProvider passwordProvider) throws IOException {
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
            return loadPuttyKeyPairs(path, passwordProvider);
        }
        try (InputStream input = Files.newInputStream(path)) {
            Iterable<KeyPair> identities = SecurityUtils.loadKeyPairIdentities(
                    null,
                    NamedResource.ofName(path.toString()),
                    input,
                    passwordProvider);
            List<KeyPair> loaded = new ArrayList<>();
            identities.forEach(loaded::add);
            if (loaded.isEmpty()) {
                throw new IOException("No private key identities found in " + path);
            }
            log.debug("OpenSSH private key identities loaded path={} identityCount={}", path, loaded.size());
            return List.copyOf(loaded);
        } catch (PassphraseRequired | InterruptedIOException control) {
            throw control;
        } catch (IOException | GeneralSecurityException | RuntimeException exception) {
            throw new IOException("Unable to read private key");
        }
    }

    KeyPair loadSelectedKey(Path path) throws IOException {
        return loadSelectedKey(new SshAuthentication.PublicKeyFile(path), null);
    }

    KeyPair loadSelectedKey(SshAuthentication.PublicKeyFile key, SshAuthPrompt.Destination destination) throws IOException {
        List<KeyPair> identities;
        try {
            identities = loadKeyPairs(key.privateKeyFile(), new KeyPassphrase(key.passphrasePrompt(), destination, key.privateKeyFile()));
        } catch (PassphraseRequired required) {
            throw new SshAuthenticationException("The selected private key needs an interactive passphrase");
        }
        KeyPair selected = identities.getFirst();
        if (identities.size() != 1 || selected.getPublic() == null || selected.getPrivate() == null) {
            throw new SshAuthenticationException("The selected private key file must contain exactly one usable identity");
        }
        return key.certificateFile() == null ? selected : withCertificate(selected, key.certificateFile(), destination.account());
    }

    private KeyPair withCertificate(KeyPair selected, Path certificateFile, String account) throws IOException {
        try {
            if (!Files.isRegularFile(certificateFile)) {
                throw new IOException();
            }
            PublicKeyEntry entry;
            try (var input = Files.newInputStream(certificateFile)) {
                byte[] data = input.readNBytes(32 * 1024 + 1);
                if (data.length > 32 * 1024) {
                    throw new IOException();
                }
                String line = new String(data, StandardCharsets.UTF_8).strip();
                if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
                    throw new IOException();
                }
                entry = PublicKeyEntry.parsePublicKeyEntry(line);
            }
            if (entry == null || !(entry.resolvePublicKey(null, Map.of(), null) instanceof OpenSshCertificate certificate)
                    || certificate.getType() != OpenSshCertificate.Type.USER || !OpenSshCertificate.isValidNow(certificate)
                    || !certificate.getPrincipals().contains(account)
                    || !KeyUtils.compareKeys(certificate.getCertPubKey(), selected.getPublic())) {
                throw new IOException();
            }
            return new KeyPair(certificate, selected.getPrivate());
        } catch (IOException | GeneralSecurityException | RuntimeException failure) {
            throw new SshAuthenticationException("The selected SSH user certificate is unreadable or does not match the key, account, or validity period");
        }
    }

    /**
     * Loads the load putty key pairs state into the current view.
     */
    private List<KeyPair> loadPuttyKeyPairs(Path path, FilePasswordProvider passwordProvider) throws IOException {
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            Collection<KeyPair> identities = PuttyKeyUtils.DEFAULT_INSTANCE.loadKeyPairs(
                    null,
                    NamedResource.ofName(path.toString()),
                    passwordProvider,
                    lines);
            if (identities.isEmpty()) {
                throw new IOException("No PuTTY private key identities found in " + path);
            }
            log.debug("PuTTY private key identities loaded path={} identityCount={}", path, identities.size());
            return List.copyOf(identities);
        } catch (PassphraseRequired | InterruptedIOException control) {
            throw control;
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

    private record KeyPassphrase(SshAuthPrompt.Passphrase prompt, SshAuthPrompt.Destination destination, Path path)
            implements FilePasswordProvider {
        private static final int MAX_ATTEMPTS = 3;

        @Override
        public String getPassword(SessionContext session, NamedResource resource, int retryIndex) throws IOException {
            if (prompt == null) {
                throw new PassphraseRequired();
            }
            ApacheMinaSshConnectionSetup.checkInterrupted();
            char[] chars = prompt.request(destination, path, retryIndex + 1);
            if (chars == null) {
                throw new InterruptedIOException("SSH private-key passphrase entry was cancelled");
            }
            try {
                ApacheMinaSshConnectionSetup.checkInterrupted();
                return new String(chars);
            } finally {
                Arrays.fill(chars, '\0');
            }
        }

        @Override
        public ResourceDecodeResult handleDecodeAttemptResult(SessionContext session, NamedResource resource,
                                                              int retryIndex, String password, Exception failure) {
            return failure != null && retryIndex + 1 < MAX_ATTEMPTS && !Thread.currentThread().isInterrupted()
                    ? ResourceDecodeResult.RETRY : ResourceDecodeResult.TERMINATE;
        }
    }

    private static final class PassphraseRequired extends IOException {
        private static final long serialVersionUID = 1L;
    }
}
