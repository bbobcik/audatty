package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.config.ConfigurationEditorPanel;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.Scope;
import cz.auderis.audatty.settings.DisplayAppearanceResolver;
import cz.auderis.corusco.core.key.ResourceKey;
import cz.auderis.corusco.core.resource.Resources;
import cz.auderis.corusco.swing.behavior.BehaviorScope;
import cz.auderis.corusco.swing.binding.SwingEdt;
import cz.auderis.corusco.swing.dialog.CancelConfirmation;
import cz.auderis.corusco.swing.dialog.FormDialog;
import cz.auderis.corusco.swing.dialog.FormDialogLifecycle;
import cz.auderis.corusco.swing.dialog.FormDialogShell;
import cz.auderis.corusco.swing.dialog.FormDialogValidationBinding;
import lombok.extern.slf4j.Slf4j;
import java.awt.Color;
import cz.auderis.audatty.app.gui.GuiLayouts;
import java.awt.Font;
import java.awt.Frame;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JOptionPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;

/**
 * Provides the Corusco-backed application preferences dialog.
 */
@Slf4j
public final class PreferencesDialog {

    private static final String DIALOG_TITLE = "Settings";
    private static final Resources RESOURCES = Resources.of(Map.ofEntries(
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_FONT_FAMILY_LABEL, "Font"),
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_FONT_SIZE_LABEL, "Font size"),
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_FONT_FACE_LABEL, "Font style"),
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_PADDING_LABEL, "Terminal padding (px)"),
            resource(ApplicationVisualPreferencesEditResources.THEME_LABEL, "Color scheme"),
            resource(ApplicationVisualPreferencesEditResources.CURSOR_STYLE_LABEL, "Cursor"),
            resource(ApplicationVisualPreferencesEditResources.FONT_RENDERING_MODE_LABEL, "Font rendering"),
            resource(ApplicationVisualPreferencesEditResources.SCROLLBACK_SIZE_LABEL, "Scrollback lines"),
            resource(ApplicationShellPreferencesEditResources.PASTE_POLICY_LABEL, "Paste policy"),
            resource(NotificationPreferencesEditResources.SILENCE_SECONDS_LABEL, "Silence before alert"),
            resource(NotificationPreferencesEditResources.ACKNOWLEDGEMENT_SECONDS_LABEL, "Badge duration"),
            resource(ApplicationSystemPreferencesEditResources.WAKE_POLICY_LABEL, "After system sleep"),
            resource(ApplicationSystemPreferencesEditResources.GESTURE_INTERVAL_MILLIS_LABEL, "Double-tap interval (ms)"),
            resource(ApplicationSystemPreferencesEditResources.FIRST_CODES_LABEL, "Category 1"),
            resource(ApplicationSystemPreferencesEditResources.SECOND_CODES_LABEL, "Category 2"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FONT_FAMILY_LABEL, "Title font"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FONT_SIZE_LABEL, "Title font size"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FONT_FACE_LABEL, "Title font style"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FOREGROUND_COLOR_LABEL, "Title foreground"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_BACKGROUND_COLOR_LABEL, "Title background"),
            resource(ApplicationPresentationPreferencesEditResources.SHOW_SPECIAL_KEYS_LABEL, "Show special keys"),
            resource(ApplicationMcpPreferencesEditResources.ENABLED_LABEL, "Enabled"),
            resource(ApplicationMcpPreferencesEditResources.BIND_ADDRESS_LABEL, "Bind address"),
            resource(ApplicationMcpPreferencesEditResources.PORT_LABEL, "Port"),
            resource(ApplicationMcpPreferencesEditResources.AUTHORIZATION_MODE_LABEL, "Authorization"),
            resource(ApplicationMcpPreferencesEditResources.ACCESS_TOKEN_HTTP_HEADER_LABEL, "Token HTTP header"),
            resource(ApplicationPreferencesActionsActions.CHOOSE_TERMINAL_FONT_TEXT, "Choose"),
            resource(ApplicationPreferencesActionsActions.CHOOSE_TITLE_FONT_TEXT, "Choose"),
            resource(ApplicationPreferencesActionsActions.CHOOSE_TITLE_FOREGROUND_COLOR_TEXT, "Choose"),
            resource(ApplicationPreferencesActionsActions.CHOOSE_TITLE_BACKGROUND_COLOR_TEXT, "Choose"),
            resource(FormDialog.OK_TEXT, "Save"),
            resource(FormDialog.CANCEL_TEXT, "Cancel")
    ));

    /**
     * Shows the application preferences dialog.
     */
    public Optional<ApplicationSettings> show(Frame owner, ApplicationSettings settings) {
        return show(owner, settings, null);
    }

    public Optional<ApplicationSettings> show(Frame owner, ApplicationSettings settings,
                                       ConfigurationEditorPanel.SequenceEditor catalog) {
        return show(owner, settings, catalog, null);
    }

    public Optional<ApplicationSettings> show(Frame owner, ApplicationSettings settings, ConfigurationEditorPanel.SequenceEditor catalog,
                                              DisplayAppearanceDialog.ReferenceDisplay referenceDisplay) {
        return show(owner, settings, catalog, referenceDisplay, null);
    }

    public Optional<ApplicationSettings> show(Frame owner, ApplicationSettings settings, ConfigurationEditorPanel.SequenceEditor catalog,
                                              DisplayAppearanceDialog.ReferenceDisplay referenceDisplay, javax.swing.JComponent snippetVariables) {
        AtomicReference<Optional<ApplicationSettings>> result = new AtomicReference<>(Optional.empty());
        runOnEdt(() -> result.set(showOnEdt(owner, settings, catalog, referenceDisplay, snippetVariables)));
        return result.get();
    }

    /**
     * Creates the tabbed content panel for tests and non-modal inspection.
     */
    JTabbedPane contentPanel() {
        AtomicReference<JTabbedPane> tabs = new AtomicReference<>();
        runOnEdt(() -> tabs.set(new ApplicationPreferencesView(RESOURCES).tabbedPane()));
        return tabs.get();
    }

    private Optional<ApplicationSettings> showOnEdt(Frame owner, ApplicationSettings settings,
                                                     ConfigurationEditorPanel.SequenceEditor catalog,
                                                     DisplayAppearanceDialog.ReferenceDisplay referenceDisplay,
                                                     javax.swing.JComponent snippetVariables) {
        SwingEdt.requireEdt();
        log.trace("Showing application preferences dialog");
        ApplicationSettings effective = settings == null ? ApplicationSettings.defaults() : settings;
        ApplicationPreferencesView view = new ApplicationPreferencesView(RESOURCES);
        if (catalog != null) view.addSequenceEditor(catalog);
        if (snippetVariables != null) view.addSnippetVariables(snippetVariables);
        var scope = Scope.application();
        var originalProfiles = effective.configurationTree().displayAppearanceProfiles(scope);
        var originalPositionPreferences = effective.configurationTree().displayPositionPreferences();
        var displayDraft = new DisplayAppearanceDraft(originalProfiles, originalPositionPreferences);
        Optional<ApplicationSettings> accepted;
        try (var session = ApplicationPreferencesSession.from(effective);
             var controller = new FormDialog<>(session, view,
                     () -> session.state().value().dirty() || catalog != null && catalog.hasDraft()
                             || !originalProfiles.equals(displayDraft.profiles())
                             || !originalPositionPreferences.equals(displayDraft.positionPreferences()), confirmDiscard(owner));
             var shell = FormDialogShell.create(owner, DIALOG_TITLE, controller);
             var lifecycle = FormDialogLifecycle.of(controller)) {
            if (referenceDisplay != null) {
                view.addDisplayAppearance(new DisplayAppearanceButton(displayDraft, () -> {
                    var regular = session.displayAppearanceBase();
                    return new DisplayAppearanceDialog.Context(referenceDisplay, true, (display, profiles) ->
                            DisplayAppearanceResolver.resolve(regular, effective.configurationTree().withDisplayAppearanceProfiles(scope, profiles),
                                    List.of(), Optional.of(display)));
                }));
            }
            BehaviorScope formScope = lifecycle.addBinding(new BehaviorScope());
            ApplicationVisualPreferencesEditBindings.install(view, session.visual(), formScope);
            ApplicationShellPreferencesEditBindings.install(view, session.shell(), formScope);
            ApplicationWorkspacePreferencesEditBindings.install(view, session.workspace(), formScope);
            ApplicationSystemPreferencesEditBindings.install(view, session.system(), formScope);
            NotificationPreferencesEditBindings.install(view.notifications(), session.notifications(), formScope);
            ApplicationPresentationPreferencesEditBindings.install(view, session.presentation(), formScope);
            ApplicationMcpPreferencesEditBindings.install(view, session.mcp(), formScope);

            shell.dialog().setResizable(true);
            HelpSurfaces.attach(shell.dialog(), "application.preferences");
            GuiLayouts.packEditor(shell.dialog(), 700, 460);
            shell.dialog()
                 .setLocationRelativeTo(owner);

            FormDialogValidationBinding validation = lifecycle.addBinding(
                    FormDialogValidationBinding.install(controller, view.validationSummary(), view.problemFocusResolver()));
            view.installDialogBindings(shell, controller, validation, lifecycle, catalog);
            view.updateFontGuidance();
            accepted = shell.showModal().acceptedValue().map(updated -> updated.withConfigurationTree(
                    updated.configurationTree().withDisplayAppearanceProfiles(scope, displayDraft.profiles())
                            .withDisplayPositionPreferences(displayDraft.positionPreferences())));
        } finally {
            if (catalog != null) catalog.discardDraft();
        }
        accepted.ifPresent(updated -> log.info(
                "Application preferences accepted mcpEnabled={} presentationSpecialKeys={} fontFamily={} fontSize={}",
                updated.mcpSettings().enabled(),
                updated.presentationSettings().showSpecialKeys(),
                updated.terminalPreferences().fontFamily(),
                updated.terminalPreferences().fontSize()));
        if (accepted.isEmpty()) {
            log.debug("Application preferences dialog cancelled");
        }
        return accepted;
    }

    private static CancelConfirmation confirmDiscard(Frame owner) {
        return () -> ResizableOptionPane.confirm(
                owner,
                "Discard unsaved preference changes?",
                DIALOG_TITLE,
                "Discard",
                JOptionPane.WARNING_MESSAGE);
    }

    private static Map.Entry<String, Object> resource(ResourceKey<String> key, String value) {
        return Map.entry(key.id(), value);
    }

    private static void runOnEdt(Runnable work) {
        if (SwingUtilities.isEventDispatchThread()) {
            work.run();
            return;
        }
        try {
            SwingUtilities.invokeAndWait(work);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while showing preferences dialog", exception);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Unable to show preferences dialog", cause);
        }
    }
}
