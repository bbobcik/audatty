package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.CommandHistorySettings;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.PresentationSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.corusco.core.form.AbstractObservableCompositeFormModel;
import cz.auderis.corusco.core.form.TextFieldModel;
import cz.auderis.corusco.core.problem.Problem;
import cz.auderis.corusco.core.problem.ProblemCode;
import cz.auderis.corusco.core.problem.ProblemSet;
import cz.auderis.corusco.core.problem.ProblemSeverity;
import cz.auderis.corusco.core.problem.ProblemTarget;

/** Combines the typed preferences drafts into a single settings transaction. */
final class ApplicationPreferencesSession extends AbstractObservableCompositeFormModel<ApplicationSettings> {

    private final ApplicationSettings original;
    private final ApplicationVisualPreferencesEditFormModel visual;
    private final ApplicationShellPreferencesEditFormModel shell;
    private final ApplicationWorkspacePreferencesEditFormModel workspace;
    private final ApplicationSystemPreferencesEditFormModel system;
    private final NotificationPreferencesEditFormModel notifications;
    private final ApplicationPresentationPreferencesEditFormModel presentation;
    private final ApplicationMcpPreferencesEditFormModel mcp;

    private ApplicationPreferencesSession(
            ApplicationSettings original,
            ApplicationVisualPreferencesEditFormModel visual,
            ApplicationShellPreferencesEditFormModel shell,
            ApplicationWorkspacePreferencesEditFormModel workspace,
            ApplicationSystemPreferencesEditFormModel system,
            NotificationPreferencesEditFormModel notifications,
            ApplicationPresentationPreferencesEditFormModel presentation,
            ApplicationMcpPreferencesEditFormModel mcp
    ) {
        super(visual, shell, workspace, system, notifications, presentation, mcp);
        this.original = original;
        this.visual = visual;
        this.shell = shell;
        this.workspace = workspace;
        this.system = system;
        this.notifications = notifications;
        this.presentation = presentation;
        this.mcp = mcp;
    }

    static ApplicationPreferencesSession from(ApplicationSettings settings) {
        TerminalPreferences terminal = settings.terminalPreferences();
        PresentationSettings presentationSettings = settings.presentationSettings();
        McpSettings mcpSettings = settings.mcpSettings();
        var layout = settings.uiLayoutSettings();
        var chrome = layout.chromeBeforeCompact() == null ? layout.chromeVisibility() : layout.chromeBeforeCompact();
        return new ApplicationPreferencesSession(
                settings,
                new ApplicationVisualPreferencesEditFormModel(new ApplicationVisualPreferencesEdit(
                        terminal.fontFamily(),
                        terminal.fontSize(),
                        nullToEmpty(terminal.fontFace()),
                        terminal.theme(),
                        terminal.cursorStyle(),
                        terminal.fontRenderingMode(),
                        terminal.scrollbackSize(), terminal.padding())),
                new ApplicationShellPreferencesEditFormModel(new ApplicationShellPreferencesEdit(terminal.pastePolicy())),
                new ApplicationWorkspacePreferencesEditFormModel(new ApplicationWorkspacePreferencesEdit(
                        chrome.manager(), chrome.detailedStatus(),
                        layout.rememberConnectionTreeExpansion(), layout.showFirstOpenSshAliasOnly())),
                new ApplicationSystemPreferencesEditFormModel(ApplicationSystemPreferencesEdit.from(settings.systemPreferences())),
                new NotificationPreferencesEditFormModel(NotificationPreferencesEdit.from(settings.systemPreferences().sessionAttention())),
                new ApplicationPresentationPreferencesEditFormModel(new ApplicationPresentationPreferencesEdit(
                        presentationSettings.titleFontFamily(),
                        presentationSettings.titleFontSize(),
                        nullToEmpty(presentationSettings.titleFontFace()),
                        nullToEmpty(presentationSettings.titleForegroundColor()),
                        nullToEmpty(presentationSettings.titleBackgroundColor()),
                        presentationSettings.showSpecialKeys())),
                new ApplicationMcpPreferencesEditFormModel(new ApplicationMcpPreferencesEdit(
                        mcpSettings.enabled(),
                        mcpSettings.bindAddress(),
                        mcpSettings.port(),
                        mcpSettings.authorizationMode(),
                        mcpSettings.accessTokenHttpHeader())));
    }

    ApplicationWorkspacePreferencesEditFormModel workspace() {
        return workspace;
    }

    ApplicationSystemPreferencesEditFormModel system() {
        return system;
    }

    NotificationPreferencesEditFormModel notifications() { return notifications; }

    ApplicationVisualPreferencesEditFormModel visual() {
        return visual;
    }

    ApplicationShellPreferencesEditFormModel shell() {
        return shell;
    }

    ApplicationPresentationPreferencesEditFormModel presentation() {
        return presentation;
    }

    ApplicationMcpPreferencesEditFormModel mcp() {
        return mcp;
    }

    TerminalPreferences displayAppearanceBase() {
        if (!visual.isCommittable()) throw new IllegalArgumentException("Appearance contains invalid fields.");
        return terminalPreferences(original.terminalPreferences().pastePolicy());
    }

    private TerminalPreferences terminalPreferences(PastePolicy pastePolicy) {
        var visualResult = visual.toResult();
        TerminalPreferences currentTerminal = original.terminalPreferences();
        return new TerminalPreferences(
                trim(visualResult.terminalFontFamily()),
                visualResult.terminalFontSize(),
                visualResult.theme(),
                visualResult.cursorStyle(),
                visualResult.fontRenderingMode(),
                visualResult.scrollbackSize(),
                pastePolicy,
                currentTerminal.borderColor(),
                currentTerminal.borderSize(),
                currentTerminal.tintColor(),
                currentTerminal.tintStrength(),
                currentTerminal.parserPluginId(), visualResult.terminalPadding(), blankToNull(visualResult.terminalFontFace()),
                currentTerminal.shellTimeout());
    }

    @Override
    protected ApplicationSettings createResult() {
        var terminalPreferences = terminalPreferences(shell.toResult().pastePolicy());
        var workspaceResult = workspace.toResult();
        var presentationResult = presentation.toResult();
        var mcpResult = mcp.toResult();
        PresentationSettings presentationSettings = new PresentationSettings(
                trim(presentationResult.titleFontFamily()),
                presentationResult.titleFontSize(),
                blankToNull(presentationResult.titleForegroundColor()),
                blankToNull(presentationResult.titleBackgroundColor()),
                presentationResult.showSpecialKeys(), blankToNull(presentationResult.titleFontFace()));
        McpSettings mcpSettings = new McpSettings(
                mcpResult.enabled(),
                trim(mcpResult.bindAddress()),
                mcpResult.port(),
                mcpResult.authorizationMode(),
                trim(mcpResult.accessTokenHttpHeader()));
        return new ApplicationSettings(
                original.applicationName(),
                original.lastHost(),
                original.lastPort(),
                original.lastUsername(),
                original.lastPrivateKeyFile(),
                terminalPreferences.scrollbackSize(),
                terminalPreferences,
                original.configurationTree(),
                mcpSettings,
                original.inputSequences(),
                presentationSettings,
                original.sensitiveTextEntries())
                .withUiLayoutSettings(workspaceLayout(original.uiLayoutSettings(), workspaceResult))
                .withSystemPreferences(system.toResult().toPreferences()
                        .withSessionAttention(notifications.toResult().toSettings()));
    }

    @Override
    protected ProblemSet validationProblems() {
        return exitCodeProblems(system.firstCodes).addAll(exitCodeProblems(system.secondCodes));
    }

    private static ProblemSet exitCodeProblems(TextFieldModel<ApplicationSystemPreferencesEdit, String> field) {
        try {
            new CommandHistorySettings.ExitHighlight(field.value(), "#000000");
            return ProblemSet.empty();
        } catch (IllegalArgumentException invalidCodes) {
            return ProblemSet.of(Problem.validation(ProblemCode.of("preferences/application/system/exit-codes"),
                    ProblemSeverity.ERROR, new ProblemTarget.Field<>(field.fieldKey()),
                    "Enter comma-separated exit codes or ascending ranges from 0 to 255."));
        }
    }

    private static UiLayoutSettings workspaceLayout(UiLayoutSettings layout, ApplicationWorkspacePreferencesEdit preferences) {
        var previous = layout.chromeBeforeCompact() == null ? layout.chromeVisibility() : layout.chromeBeforeCompact();
        var normal = new UiLayoutSettings.ChromeVisibility(preferences.connectionsVisible(), preferences.statusBarVisible(),
                previous.sessionToolbar());
        boolean compact = layout.chromeBeforeCompact() != null;
        return layout.withWorkspacePreferences(preferences.rememberTreeExpansion(), preferences.firstOpenSshAliasOnly(),
                compact ? layout.chromeVisibility() : normal, compact ? normal : null);
    }
    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private static String blankToNull(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : value;
    }

    private static String trim(String text) {
        return text == null ? "" : text.trim();
    }
}
