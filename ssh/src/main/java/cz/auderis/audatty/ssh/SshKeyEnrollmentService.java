package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Human-reviewed enrollment and rotation for one authorized SSH account and verified peer. */
public final class SshKeyEnrollmentService {

    private final SelectedKeyVerifier verifier;

    public SshKeyEnrollmentService(ApacheMinaSshConnectionSetup connections) {
        this(connections::verifySelectedKeyWithKnownHost);
    }

    SshKeyEnrollmentService(SelectedKeyVerifier verifier) {
        this.verifier = verifier;
    }

    /** Host, port and account selected by the operator before a connection starts. */
    public record Destination(String host, int port, String account) {
        boolean matches(SshConnectionBinding binding) {
            return host.equalsIgnoreCase(binding.host()) && port == binding.port() && account.equals(binding.account());
        }
    }

    public record Review(Destination destination, Path selectedPrivateKey, SshEnrollmentKey.PublicPart publicKey) {
        public Review {
            Objects.requireNonNull(destination);
            Objects.requireNonNull(selectedPrivateKey);
            Objects.requireNonNull(publicKey);
        }

        @Override
        public String toString() {
            return "Key enrollment review for " + destination + " (" + publicKey.fingerprint() + ")";
        }
    }

    public Review select(Destination destination, Path privateKey) throws IOException {
        var absolute = privateKey.toAbsolutePath().normalize();
        return new Review(destination, absolute, SshEnrollmentKey.inspect(absolute));
    }

    public Review generate(Destination destination, Path privateKey) throws IOException {
        var absolute = privateKey.toAbsolutePath().normalize();
        return new Review(destination, absolute, SshEnrollmentKey.generate(absolute));
    }

    /** Verifies manual enrollment with a fresh SSH login using the reviewed key only. */
    public SshConnectionBinding verify(Review review) throws IOException {
        var destination = review.destination();
        var parameters = new SshConnectionParameters(destination.host(), destination.port(), destination.account(),
                new SshAuthentication.PublicKeyFile(review.selectedPrivateKey()));
        var binding = verifier.verify(parameters, review.publicKey().fingerprint());
        if (!destination.matches(binding) || binding.purpose() != SshSessionAuthentication.Purpose.KEY_VERIFICATION
                || binding.hostKey().status() != HostKeyVerificationStatus.KNOWN_MATCH) {
            throw new IOException("Selected-key verification returned a different connection identity");
        }
        return binding;
    }

    @FunctionalInterface
    interface SelectedKeyVerifier {
        SshConnectionBinding verify(SshConnectionParameters parameters, String expectedFingerprint) throws IOException;
    }

    /**
     * Qualified server adapter, operating through a caller-authorized and verified connection.
     * Implementations must enforce ownership, permissions, symlink confinement and the revision check
     * at the same atomic boundary as each write, including with noncooperating writers.
     * Each operation preserves unrelated records, options and metadata. Unknown outcome requires
     * a new authoritative inspection. A generic SSH/SFTP connection cannot implement this contract.
     */
    public interface TransactionalAuthorization {
        SshConnectionBinding binding();

        Snapshot inspect() throws IOException;

        Change append(String expectedRevision, SshEnrollmentKey.PublicPart publicKey) throws IOException;

        Change removeExactly(String expectedRevision, String oldFingerprint, String verifiedFingerprint) throws IOException;
    }

    public enum Ownership { USER_MANAGED, CENTRALLY_MANAGED, UNKNOWN }

    public record Snapshot(Ownership ownership, String revision) { }

    public enum Change { INSTALLED, ALREADY_PRESENT, REMOVED, CONFLICT, REFUSED }

    public enum Status { CANCELLED, CENTRALLY_MANAGED, UNSAFE_SERVER, CONFLICT, REFUSED, UNVERIFIED, VERIFIED, ROTATED }

    public record Enrollment(Status status, Change write, FreshVerification verification) { }

    /** Evidence tied to the exact backend and selected-key connection. */
    public static final class FreshVerification {
        private final Review review;
        private final TransactionalAuthorization backend;
        private final SshConnectionBinding binding;

        private FreshVerification(Review review, TransactionalAuthorization backend, SshConnectionBinding binding) {
            this.review = review;
            this.backend = backend;
            this.binding = binding;
        }
    }

    public Enrollment enroll(Review review, TransactionalAuthorization backend, BooleanSupplier stillApproved) throws IOException {
        if (cancelled(stillApproved)) {
            return new Enrollment(Status.CANCELLED, null, null);
        }
        if (!review.destination().matches(backend.binding())
                || backend.binding().hostKey().status() != HostKeyVerificationStatus.KNOWN_MATCH) {
            return new Enrollment(Status.REFUSED, Change.REFUSED, null);
        }
        Snapshot snapshot = backend.inspect();
        if (snapshot.ownership() == Ownership.CENTRALLY_MANAGED) {
            return new Enrollment(Status.CENTRALLY_MANAGED, null, null);
        }
        if (snapshot.ownership() != Ownership.USER_MANAGED || snapshot.revision() == null || snapshot.revision().isBlank()) {
            return new Enrollment(Status.UNSAFE_SERVER, null, null);
        }
        if (cancelled(stillApproved)) {
            return new Enrollment(Status.CANCELLED, null, null);
        }
        Change write = backend.append(snapshot.revision(), review.publicKey());
        if (write != Change.INSTALLED && write != Change.ALREADY_PRESENT) {
            return new Enrollment(write == Change.CONFLICT ? Status.CONFLICT : Status.REFUSED, write, null);
        }
        if (cancelled(stillApproved)) {
            return new Enrollment(Status.CANCELLED, write, null);
        }
        try {
            var verified = verify(review);
            if (cancelled(stillApproved) || !samePeer(backend.binding(), verified)
                    || backend.binding().attemptId().equals(verified.attemptId())) {
                return new Enrollment(Status.UNVERIFIED, write, null);
            }
            return new Enrollment(Status.VERIFIED, write, new FreshVerification(review, backend, verified));
        } catch (IOException unavailable) {
            return new Enrollment(Status.UNVERIFIED, write, null);
        }
    }

    /**
     * Removes a distinct old key only on a separately approved, reviewed revision.
     * Repeats selected-key login immediately before submitting the atomic removal.
     * The server must retain the verified key and reject ambiguous old identities.
     */
    public Status rotate(FreshVerification previous, String reviewedRevision, String oldFingerprint,
                         BooleanSupplier stillApproved) throws IOException {
        if (previous == null || oldFingerprint == null || !oldFingerprint.matches("SHA256:[A-Za-z0-9+/]{43}")
                || reviewedRevision == null || reviewedRevision.isBlank()
                || oldFingerprint.equals(previous.review.publicKey().fingerprint())) {
            return Status.REFUSED;
        }
        if (cancelled(stillApproved)) {
            return Status.CANCELLED;
        }
        if (!samePeer(previous.binding, previous.backend.binding()) || !previous.review.destination().matches(previous.backend.binding())) {
            return Status.REFUSED;
        }
        SshConnectionBinding current;
        try {
            current = verify(previous.review);
        } catch (IOException failure) {
            return Status.UNVERIFIED;
        }
        if (!samePeer(previous.binding, current) || previous.binding.attemptId().equals(current.attemptId())) {
            return Status.UNVERIFIED;
        }
        Snapshot observed = previous.backend.inspect();
        if (observed.ownership() != Ownership.USER_MANAGED) {
            return observed.ownership() == Ownership.CENTRALLY_MANAGED ? Status.CENTRALLY_MANAGED : Status.UNSAFE_SERVER;
        }
        if (!reviewedRevision.equals(observed.revision())) {
            return Status.CONFLICT;
        }
        if (cancelled(stillApproved)) {
            return Status.CANCELLED;
        }
        return switch (previous.backend.removeExactly(reviewedRevision, oldFingerprint, previous.review.publicKey().fingerprint())) {
            case REMOVED -> Status.ROTATED;
            case CONFLICT -> Status.CONFLICT;
            default -> Status.REFUSED;
        };
    }

    private static boolean cancelled(BooleanSupplier approved) {
        return Thread.currentThread().isInterrupted() || !approved.getAsBoolean();
    }

    private static boolean samePeer(SshConnectionBinding expected, SshConnectionBinding actual) {
        return expected.directPeer().equals(actual.directPeer())
                && expected.hostKey().identity().keyDetails().fingerprint()
                        .equals(actual.hostKey().identity().keyDetails().fingerprint());
    }
}
