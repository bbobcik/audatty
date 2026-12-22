package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.LegacyCredentialReport;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import java.io.IOException;
import java.util.function.BooleanSupplier;

final class CredentialMigrationDialog {
    private CredentialMigrationDialog() {
    }

    static void show(JFrame frame, ApplicationSettingsStore store, BooleanSupplier appActive) {
        if (!appActive.getAsBoolean()) {
            return;
        }
        try {
            var pending = store.inspectLegacyCredentials();
            if (pending.isEmpty()) {
                ResizableOptionPane.showMessageDialog(frame, "The active settings file has no known legacy credentials.",
                        "Credential Migration", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            LegacyCredentialReport report = pending.orElseThrow();
            String inventory = """
                    Sensitive text values: %d
                    MCP token: %s
                    Saved command and sequence fields to review: %d
                    Other fields matching a legacy credential: %d
                    Possible settings backups in the profile: %d
                    Profile and settings access: %s
                    """.formatted(report.sensitiveEntries(), report.mcpToken() ? "present" : "absent",
                    report.reviewFields(), report.matchingFields(), report.backups(),
                    report.privateAccess() ? "private" : "needs review");
            String recovery = """
                    Recover or replace the old credentials first, and check the saved commands and sequences for secrets.
                    Use private storage for any copies you retain. You will need to re-enter credentials after migration.
                    """;
            if (!report.canMigrate()) {
                ResizableOptionPane.showMessageDialog(frame, inventory + "\n" + recovery + """

                        Restrict profile and settings access, remove embedded credentials from other fields,
                        and account for possible backup files before returning here.
                        See ADR 0024 for recovery instructions.
                        """, "Credential Migration", JOptionPane.WARNING_MESSAGE);
                return;
            }
            Object[] choices = {"I've recovered the credentials and reviewed the commands", "Keep Legacy Settings"};
            int choice = ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(inventory + "\n" + recovery, "trust.credential-migration"),
                    "Credential Migration", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                    null, choices, choices[1]);
            if (choice == 0 && appActive.getAsBoolean()) {
                store.migrateLegacyCredentials(report);
                ResizableOptionPane.showMessageDialog(frame, "Migration committed. Restart Audatty to reload settings.",
                        "Credential Migration", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (IOException exception) {
            ResizableOptionPane.showMessageDialog(frame, exception.getMessage(), "Credential Migration", JOptionPane.ERROR_MESSAGE);
        }
    }
}
