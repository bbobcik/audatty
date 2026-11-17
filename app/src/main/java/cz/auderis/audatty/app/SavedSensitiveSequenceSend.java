package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import java.awt.Component;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.LoggerFactory;

/** Unlocks and writes one reviewed saved sequence without exposing its value to the caller. */
final class SavedSensitiveSequenceSend {
    enum Failure {
        INPUT_TARGET_CHANGED("Sensitive text was not sent. Check the session and selected snippet, then try again."),
        VAULT_NOT_UNLOCKED("Unlock the sensitive text vault and try again."),
        SNIPPET_VALUE_MISSING("This snippet has no saved value. Use Set Value in Input Sequences and try again."),
        WRITE_NOT_COMPLETED("The send did not complete. Check the connection and snippet before retrying.");

        private final String guidance;

        Failure(String guidance) { this.guidance = guidance; }

        String guidance() { return guidance; }

        Failure report() {
            OperationDiagnostics.report(LoggerFactory.getLogger(SavedSensitiveSequenceSend.class),
                    "Send sensitive input sequence", name(), guidance);
            return this;
        }
    }

    private SavedSensitiveSequenceSend() {}

    static Failure send(Component owner, SensitiveTextVault vault, InputSequenceDialog.Choice choice,
                        BooleanSupplier current, Predicate<char[]> writer) {
        return write(current, () -> VaultAccessDialog.unlock(owner, vault), () -> vault.recall(choice.entry().vaultId()), writer);
    }

    static Failure write(BooleanSupplier current, BooleanSupplier unlock, Supplier<Optional<char[]>> recall,
                        Predicate<char[]> writer) {
        if (!current.getAsBoolean()) return Failure.INPUT_TARGET_CHANGED.report();
        if (!unlock.getAsBoolean()) return Failure.VAULT_NOT_UNLOCKED.report();
        if (!current.getAsBoolean()) return Failure.INPUT_TARGET_CHANGED.report();
        char[] value = recall.get().orElse(null);
        try {
            if (value == null || value.length == 0) {
                return Failure.SNIPPET_VALUE_MISSING.report();
            }
            return current.getAsBoolean() && writer.test(value) ? null : Failure.INPUT_TARGET_CHANGED.report();
        } finally {
            if (value != null) Arrays.fill(value, '\0');
        }
    }

}
