package cz.auderis.audatty.settings;

import java.util.List;

/** Display-safe results of the read-only OpenSSH compatibility review. */
public final class SshConfigCompatibility {
    private SshConfigCompatibility() {}

    public record Location(String source, int line) {
        public String label() {
            return line == 0 ? source : source + " line " + line;
        }
    }

    public record Value(String value, Location origin) {}

    public record Diagnostic(String directive, String detail, Location origin) {}

    public record Resolution(Value host, Value user, Value port, List<Location> identityFiles,
                             boolean identityDiffers, List<Diagnostic> diagnostics) {
        public Resolution {
            identityFiles = List.copyOf(identityFiles);
            diagnostics = List.copyOf(diagnostics);
        }
    }
}
