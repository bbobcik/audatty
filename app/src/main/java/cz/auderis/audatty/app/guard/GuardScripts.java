package cz.auderis.audatty.app.guard;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The server scripts of the lockout safety net, assembled for one kind of change.
 * The result travels inside a quoted shell command, so it may not contain characters
 * that Bash, Zsh or fish read differently inside single quotes.
 */
final class GuardScripts {
    private GuardScripts() {}

    /** @param kindResource the file that defines the kind_ functions, such as {@code ssh-server.sh} */
    static String server(String kindResource) {
        return List.of("restore-common.sh", kindResource, "runner.sh", "arm.sh").stream()
                .map(GuardScripts::resource).collect(Collectors.joining());
    }

    static String resource(String name) {
        try (var input = GuardScripts.class.getResourceAsStream(name)) {
            if (input == null) throw new IllegalStateException("Missing safety net script " + name);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
