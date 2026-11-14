package cz.auderis.audatty.app;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.semantic.SessionSemanticSnapshot;
import cz.auderis.audatty.ssh.SshConnectionParameters;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/** Selects an advisory directory for the SFTP target from a captured live shell attempt. */
final class SftpInitialDirectory {
    private static final Duration MAX_DIRECTORY_AGE = Duration.ofMinutes(15);

    private SftpInitialDirectory() {}

    static Optional<SessionCurrentDirectory> suggested(SessionSemanticSnapshot snapshot, Instant now) {
        if (snapshot.connectionState().filter("CONNECTED"::equals).isEmpty()) {
            return Optional.empty();
        }
        return snapshot.currentDirectory().filter(directory -> !directory.hostMismatch() && !directory.host().isBlank()
                && directory.host().equalsIgnoreCase(directory.expectedHost())
                && directory.path().startsWith("/") && directory.path().codePoints().noneMatch(Character::isISOControl)
                && !directory.observedAt().isAfter(now)
                && Duration.between(directory.observedAt(), now).compareTo(MAX_DIRECTORY_AGE) < 0);
    }

    static Optional<SessionCurrentDirectory> reviewable(SessionSemanticSnapshot snapshot, SshConnectionParameters target,
                                                       Instant now, boolean live) {
        if (!live || snapshot.identity().filter(identity -> identity.remoteHost().equalsIgnoreCase(target.host())
                && identity.remotePort() == target.port() && identity.username().equals(target.username())).isEmpty()) {
            return Optional.empty();
        }
        return suggested(snapshot, now).filter(directory -> directory.host().equalsIgnoreCase(target.host()));
    }
}
