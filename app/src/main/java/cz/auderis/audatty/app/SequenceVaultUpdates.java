package cz.auderis.audatty.app;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Coordinates catalog publication with the separately encrypted value store. */
final class SequenceVaultUpdates {
    private SequenceVaultUpdates() {}

    static boolean publish(SensitiveTextVault vault, String newId, char[] value,
                           BooleanSupplier publishMetadata, Predicate<String> referenced) throws IOException {
        vault.save(newId, value);
        boolean saved = false;
        try {
            saved = publishMetadata.getAsBoolean();
            return saved;
        } finally {
            if (!saved) forgetUnused(vault, newId, referenced);
        }
    }

    static void forgetUnused(SensitiveTextVault vault, String id, Predicate<String> referenced) throws IOException {
        if (id != null && vault.exists() && !referenced.test(id)) vault.forget(id);
    }
}
