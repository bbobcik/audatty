package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Transient input for SSH login or local key decryption. */
public final class SshAuthPrompt {
    private SshAuthPrompt() {}

    public record Destination(String host, int port, String account, SshSessionAuthentication.Purpose purpose) {
        static Destination from(SshConnectionParameters parameters, SshSessionAuthentication.Purpose purpose) {
            return new Destination(parameters.host(), parameters.port(), parameters.username(), purpose);
        }
    }

    /** Returns a new char array owned by the caller, or null to cancel. */
    @FunctionalInterface
    public interface Passphrase {
        char[] request(Destination destination, Path keyFile, int attempt) throws IOException;
    }

    /** Returns one owned char array per question, or null to cancel. */
    @FunctionalInterface
    public interface Challenge {
        List<char[]> respond(Destination destination, Round round) throws IOException;
    }

    /** Approves using a specific local signing identity for this login. */
    @FunctionalInterface
    public interface AgentApproval {
        boolean approve(Destination destination, String keyFingerprint) throws IOException;
    }

    public record Round(int number, String name, String instructions, List<Question> questions) {
        public Round {
            questions = List.copyOf(questions);
        }
    }

    public record Question(String text, boolean echo) {}
}
