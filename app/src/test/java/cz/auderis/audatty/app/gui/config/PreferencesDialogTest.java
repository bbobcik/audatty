package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.corusco.core.value.StandardChangeOrigin;
import cz.auderis.corusco.swing.binding.SwingEdt;
import cz.auderis.corusco.swing.dialog.FormDialog;
import cz.auderis.corusco.swing.dialog.FormDialogLifecycle;
import cz.auderis.corusco.swing.dialog.FormDialogValidationBinding;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JLabel;
import javax.swing.JPanel;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies application preferences tab assembly.
 */
class PreferencesDialogTest {

    @Test
    void shouldStartOnEditableAppearanceSettingsAndShowTaskCategories() {
        // Given
        PreferencesDialog dialog = new PreferencesDialog();

        // When
        var tabs = dialog.contentPanel();

        // Then
        assertThat(tabs.getTabCount()).isEqualTo(7);
        assertThat(tabs.getTabPlacement()).isEqualTo(javax.swing.JTabbedPane.LEFT);
        assertThat(tabs.getSelectedIndex()).isZero();
        assertThat(tabTitles(tabs)).containsExactly(
                "Appearance",
                "Terminal",
                "Notifications",
                "Workspace",
                "System",
                "Presentation",
                "AI Access");
    }

    @ParameterizedTest
    @CsvSource(value = {"128-255;true", "12, 3-5;true", "255-128;false", "256;false", "3,,5;false"}, delimiter = ';')
    void validatesHistoryRangesBeforeSavingSystemPreferences(String codes, boolean valid) {
        try (var session = ApplicationPreferencesSession.from(ApplicationSettings.defaults())) {
            session.system().firstCodes.setRawText(codes, StandardChangeOrigin.USER);
            assertThat(session.isCommittable()).isEqualTo(valid);
            if (valid) {
                assertThat(session.toResult().systemPreferences().commandHistory().first().codes()).isEqualTo(codes);
            }
        }
    }

    @Test
    void savesNotificationChangesInTheApplicationDraft() {
        try (var session = ApplicationPreferencesSession.from(ApplicationSettings.defaults())) {
            session.notifications().silenceSeconds.setRawText("0", StandardChangeOrigin.USER);
            assertThat(session.isCommittable()).isFalse();
            session.notifications().silenceSeconds.setRawText("75", StandardChangeOrigin.USER);
            assertThat(session.isCommittable()).isTrue();
            assertThat(session.toResult().systemPreferences().sessionAttention().silenceSeconds()).isEqualTo(75);
        }
    }

    @Test
    void shouldRefreshSaveAndValidationAcrossPreferencesTabs() {
        SwingEdt.runAndWait(() -> {
            ApplicationSettings original = ApplicationSettings.defaults();
            JLabel summary = new JLabel();
            try (var session = ApplicationPreferencesSession.from(original);
                 var lifecycle = FormDialogLifecycle.of(new FormDialog<>(session, new JPanel()))) {
                var dialog = lifecycle.dialog();
                lifecycle.addBinding(FormDialogValidationBinding.install(dialog, summary));
                var fontSize = session.visual().terminalFontSize;
                var bindAddress = session.mcp().bindAddress;
                String originalFontSize = fontSize.rawText().value();
                String originalBindAddress = bindAddress.rawText().value();

                fontSize.setRawText("invalid", StandardChangeOrigin.USER);
                assertThat(fontSize.rawText().value()).isEqualTo("invalid");
                assertThat(dialog.okCommand().enabled().value()).isFalse();
                assertThat(summary.getText()).isNotBlank();
                assertThat(dialog.dirtyState().isDirty()).isTrue();

                bindAddress.setRawText("0.0.0.0", StandardChangeOrigin.USER);
                fontSize.setRawText(originalFontSize, StandardChangeOrigin.USER);
                assertThat(dialog.okCommand().enabled().value()).isFalse();
                assertThat(summary.getText()).isNotBlank();

                bindAddress.setRawText(originalBindAddress, StandardChangeOrigin.USER);
                assertThat(dialog.okCommand().enabled().value()).isTrue();
                assertThat(summary.getText()).isEmpty();
                assertThat(dialog.dirtyState().isDirty()).isFalse();
            }
        });
    }

    @Test
    void shouldRetainEditsWhenDiscardIsDeclinedAndResetWhenConfirmed() {
        SwingEdt.runAndWait(() -> {
            AtomicBoolean confirmDiscard = new AtomicBoolean();
            try (var session = ApplicationPreferencesSession.from(ApplicationSettings.defaults());
                 var dialog = new FormDialog<>(session, new JPanel(), () -> session.state().value().dirty(), confirmDiscard::get)) {
                var fontSize = session.visual().terminalFontSize;
                String originalFontSize = fontSize.rawText().value();
                fontSize.setRawText("invalid", StandardChangeOrigin.USER);

                assertThat(dialog.cancel()).isFalse();
                assertThat(fontSize.rawText().value()).isEqualTo("invalid");

                confirmDiscard.set(true);
                assertThat(dialog.cancel()).isTrue();
                assertThat(dialog.result().acceptedValue()).isEmpty();
                assertThat(fontSize.rawText().value()).isEqualTo(originalFontSize);
                assertThat(dialog.dirtyState().isDirty()).isFalse();
            }
        });
    }

    @Test
    void shouldSavePreferencesAndKeepStoredWindowLayout() {
        SwingEdt.runAndWait(() -> {
            UiLayoutSettings layout = new UiLayoutSettings(900, 600, 250, true, List.of("application"), "application");
            ApplicationSettings original = ApplicationSettings.defaults().withUiLayoutSettings(layout);
            try (var session = ApplicationPreferencesSession.from(original);
                 var dialog = new FormDialog<>(session, new JPanel())) {
                session.visual().terminalFontSize.setRawText("24", StandardChangeOrigin.USER);
                session.visual().theme.setValue(TerminalThemeName.LIGHT, StandardChangeOrigin.USER);
                session.shell().pastePolicy.setValue(PastePolicy.REJECT_MULTILINE, StandardChangeOrigin.USER);

                assertThat(dialog.accept()).isTrue();
                ApplicationSettings saved = dialog.result().acceptedValue().orElseThrow();
                assertThat(saved.terminalPreferences().fontSize()).isEqualTo(24);
                assertThat(saved.terminalPreferences().theme()).isEqualTo(TerminalThemeName.LIGHT);
                assertThat(saved.terminalPreferences().pastePolicy()).isEqualTo(PastePolicy.REJECT_MULTILINE);
                assertThat(saved.uiLayoutSettings()).isEqualTo(layout);
                assertThat(saved.mcpSettings()).isEqualTo(original.mcpSettings());
                assertThat(dialog.dirtyState().isDirty()).isFalse();
            }
        });
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            5, false
            6, true
            72, true
            73, false
            """)
    void shouldValidateGeneratedVisualFontSizeRange(String rawFontSize, boolean expectedCommittable) {
        // Given
        ApplicationVisualPreferencesEditFormModel model = new ApplicationVisualPreferencesEditFormModel(
                new ApplicationVisualPreferencesEdit(
                        "Monospaced",
                        14,
                        "",
                        TerminalThemeName.DARK,
                        CursorStyle.BLOCK,
                        FontRenderingMode.ANTIALIAS,
                        10_000, 4));

        // When
        model.terminalFontSize.setRawText(rawFontSize, StandardChangeOrigin.USER);

        // Then
        assertThat(model.isCommittable()).isEqualTo(expectedCommittable);
    }

    @ParameterizedTest
    @CsvSource({"999,false", "1000,true", "200000,true", "1000001,false"})
    void shouldValidateTheScrollbackRange(String rawSize, boolean expectedCommittable) {
        try (var session = ApplicationPreferencesSession.from(ApplicationSettings.defaults())) {
            session.visual().scrollbackSize.setRawText(rawSize, StandardChangeOrigin.USER);
            assertThat(session.visual().isCommittable()).isEqualTo(expectedCommittable);
        }
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            127.0.0.1, true
            0.0.0.0, false
            localhost, false
            """)
    void shouldValidateGeneratedMcpBindAddress(String bindAddress, boolean expectedCommittable) {
        // Given
        ApplicationMcpPreferencesEditFormModel model = new ApplicationMcpPreferencesEditFormModel(
                new ApplicationMcpPreferencesEdit(
                        true,
                        McpSettings.DEFAULT_BIND_ADDRESS,
                        McpSettings.DEFAULT_PORT,
                        McpAuthorizationMode.APPROVAL_DIALOG,
                        McpSettings.DEFAULT_ACCESS_TOKEN_HTTP_HEADER));

        // When
        model.bindAddress.setRawText(bindAddress, StandardChangeOrigin.USER);

        // Then
        assertThat(model.isCommittable()).isEqualTo(expectedCommittable);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            CONFIRM_MULTILINE
            PASTE_IMMEDIATELY
            REJECT_MULTILINE
            """)
    void shouldCommitGeneratedShellPastePolicy(PastePolicy pastePolicy) {
        // Given
        ApplicationShellPreferencesEditFormModel model =
                new ApplicationShellPreferencesEditFormModel(new ApplicationShellPreferencesEdit(PastePolicy.CONFIRM_MULTILINE));

        // When
        model.pastePolicy.setValue(pastePolicy, StandardChangeOrigin.USER);

        // Then
        assertThat(model.toResult()
                        .pastePolicy()).isEqualTo(pastePolicy);
    }

    private String[] tabTitles(javax.swing.JTabbedPane tabs) {
        String[] titles = new String[tabs.getTabCount()];
        for (int i = 0; i < tabs.getTabCount(); i++) {
            titles[i] = tabs.getTitleAt(i);
        }
        return titles;
    }
}
