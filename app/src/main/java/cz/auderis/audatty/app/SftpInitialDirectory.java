package cz.auderis.audatty.app;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;

import java.util.Optional;

/**
 * Carries sftp initial directory data across desktop application boundaries.
 */

record SftpInitialDirectory(String path, boolean trusted, String detail) {

    public SftpInitialDirectory {
        path = path == null ? "" : path;
        detail = detail == null ? "" : detail;
    }

    /**
     * Creates state from the from representation.
     */
    static SftpInitialDirectory from(Optional<SessionCurrentDirectory> currentDirectory) {
        if (currentDirectory.isEmpty()) {
            return none();
        }
        return from(currentDirectory.get());
    }

    static SftpInitialDirectory none() {
        return new SftpInitialDirectory("", false, "No terminal current directory is available.");
    }

    /**
     * Creates state from the from representation.
     */
    static SftpInitialDirectory from(SessionCurrentDirectory currentDirectory) {
        if (currentDirectory.path()
                            .isBlank()) {
            return new SftpInitialDirectory("", false, "The terminal did not report a remote directory path.");
        }
        if (currentDirectory.hostMismatch()) {
            String expectedHost = currentDirectory.expectedHost()
                                                  .isBlank()
                    ? "the SSH session host"
                    : currentDirectory.expectedHost();
            String announcedHost = currentDirectory.host()
                                                   .isBlank()
                    ? "an unspecified host"
                    : currentDirectory.host();
            return new SftpInitialDirectory(
                    currentDirectory.path(),
                    false,
                    "The terminal reported " + announcedHost + ", but this SFTP session targets " + expectedHost + ".");
        }
        return new SftpInitialDirectory(
                currentDirectory.path(),
                true,
                "Reported by the terminal with " + currentDirectory.provenance()
                                                                   .source() + ".");
    }

    boolean available() {
        return !path.isBlank();
    }

}
