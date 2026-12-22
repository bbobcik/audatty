# Audatty desktop application package

## Overview

This package assembles the Swing desktop and coordinates application workflows across the settings store, SSH services, terminal panels, and MCP server.

## Package layout

- The root holds startup, Guice assembly, and cross-feature desktop composition.
- `MainWindowFactory` wires the frame and the desktop workflows.
- Its collaborators own window shutdown, exact session admission and retirement, action policy, operator tools, configuration publication, and preference transactions.
- `launch` owns validated launch intents, `workspace` stores profiles and placement metadata, and `gui.workspace` owns arrangement and review.
- `gui.workspace` owns the named workspace document, session slot restoration, display changes, and anonymous per-display state, including ordered persistence.
- `session` owns terminal I/O and the connection-attempt lifecycle, and `gui.session` owns desktop session identity, windows, focus, and session tools.
- The session coordinator keeps connection ordering and delegates shell command tracking, clipboard review, and sensitive-attempt capture boundaries to session-local owners.
- `gui.connection` owns the connection tree, inventory, saved-connection admission, and ad hoc connections, and `gui.config` owns preferences and configuration panels.
- `gui.session` registers desktop sessions and supplies their live rows and selection to the connection views.
- `gui.sftp` owns desktop transfer entry points, file-transfer panes, and the copy queue, and `sftp` owns transfer activity and the reviewed initial-directory policy shared across the desktop.
- `mcp` owns application endpoint registration and authority, and `gui.mcp` owns the desktop approval and token dialogs.
- `help` loads and searches the baked help topics, and `gui.help` owns the help window and resolves menu paths and shortcuts from the live menu bar.
- A new window, settings page or menu command needs a `HelpSurfaces` mark or command id that a topic in `app/src/main/help/en/catalog.json` lists as a surface, or an exemption there.
- An error message built with `HelpSurfaces.problem` shows a Help link when a topic lists `problem.<REASON>`, and a session failure uses the `failure.<kind>` surface from `UserDiagnostic`.
- Omni-command opens a help topic with the `?` prefix.
- The `gui.editor`, `gui.diagnostics`, `gui.presentation`, `gui.forwarding`, and `gui.probe` packages group their respective windows and supporting components.
- Compiled dependency checks guard the package directions behind the command-receipt interface, supplied session rows, and MCP desktop callbacks.

## Interface

- [`AudattyApplication.main`](../../../app/src/main/java/cz/auderis/audatty/app/AudattyApplication.java#L30) dispatches the desktop CLI through Picocli, and [`AudattyApplication.createInjector`](../../../app/src/main/java/cz/auderis/audatty/app/AudattyApplication.java#L46) builds the Guice injector for the application profile.
- [`AudattyModule.configure`](../../../app/src/main/java/cz/auderis/audatty/app/AudattyModule.java#L50) installs settings, configuration tabs, MCP, SSH, and terminal Swing modules and selects the desktop implementations of host-key prompts, SSH, SFTP, probes, and terminal feature policy.
- [`AudattyLauncher.launch`](../../../app/src/main/java/cz/auderis/audatty/app/AudattyLauncher.java#L31) starts the desktop and returns a future tied to the window lifetime, while [`MainWindowFactory.create`](../../../app/src/main/java/cz/auderis/audatty/app/MainWindowFactory.java) wires the connection tree, workspace, actions, and shutdown into a Swing frame.
- [`ConnectDialog.show`](../../../app/src/main/java/cz/auderis/audatty/app/gui/connection/ConnectDialog.java) returns connection parameters for an accepted form, and [`PreferencesDialog.show`](../../../app/src/main/java/cz/auderis/audatty/app/gui/config/PreferencesDialog.java) returns the accepted application settings candidate.
- Connection authentication and inventory organization dialogs live in `gui.connection`, while the shared sensitive-text prompt lives in `gui.dialog`.
- Application preferences and their generated Corusco companions live in `gui.config`, with the input-sequence editor supplied through the `SequenceEditor` contract.
- [`InputSequenceCatalogEditor.canLeave`](../../../app/src/main/java/cz/auderis/audatty/app/InputSequenceCatalogEditor.java#L207) gates navigation on an explicit save or discard when an input-sequence draft has changes.
- [`TerminalSessionCoordinator`](../../../app/src/main/java/cz/auderis/audatty/app/session/TerminalSessionCoordinator.java) connects, reconnects, and closes the connection behind a terminal panel.
- Session-local owners handle guarded input dispatch, semantic event routing, timeout protection, forwarding activity, and capture state.
- [`MultiSessionCoordinator.createSession`](../../../app/src/main/java/cz/auderis/audatty/app/MultiSessionCoordinator.java#L31) assigns a runtime ID and starts an injected coordinator for the supplied panel, and [`closeSession`](../../../app/src/main/java/cz/auderis/audatty/app/MultiSessionCoordinator.java#L95) removes that managed session by ID.
- [`SessionWorkspace`](../../../app/src/main/java/cz/auderis/audatty/app/gui/session/SessionWorkspace.java) owns the desktop's live runtime identities, activation and window placement, and retiring cleanup stages, and applies completion effects on the Swing event thread.
- [`SwingSessionLifecycleDelegate`](../../../app/src/main/java/cz/auderis/audatty/app/gui/session/SwingSessionLifecycleDelegate.java) dispatches authorized lifecycle requests to that workspace and narrow desktop callbacks while preserving the live permission check.
- [`AppMcpModule.configure`](../../../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpModule.java#L23) binds application status, capability coverage, saved-profile, and active-session sources and registers generated endpoint contributions.
- [`TerminalControlMcpOperations.openSession`](../../../app/src/main/java/cz/auderis/audatty/app/mcp/TerminalControlMcpOperations.java#L50) delegates desktop session lifecycle requests to the app service, and [`sendTerminalText`](../../../app/src/main/java/cz/auderis/audatty/app/mcp/TerminalControlMcpOperations.java#L160) delegates terminal input to the session registry.
- [`DiagnosticsMcpOperations.readConnectionDiagnostics`](../../../app/src/main/java/cz/auderis/audatty/app/mcp/DiagnosticsMcpOperations.java#L73) exposes passive connection diagnostics, and [`ProbeMcpOperations.runProbe`](../../../app/src/main/java/cz/auderis/audatty/app/mcp/ProbeMcpOperations.java#L113) executes configured probes for authorized profiles and returns structured results.

- [Configuration tab assembly](./config.md) defines configuration scopes and builds tabbed editors.
- [Live communication capture](./diagnostics.md) provides the bounded capture and formatting model.
- [Swing presentation](./gui/README.md) groups the workspace, tree, dialog, and settings components.
- [Application logging](./logging.md) configures local diagnostics and redaction.
- [Terminal feature policy](./policy.md) evaluates paste, clipboard, and hyperlink events.
- [Session semantics](./semantic.md) tracks advisory terminal and connection observations.

## Invariants

- [`AudattyCommand.call`](../../../app/src/main/java/cz/auderis/audatty/app/AudattyCommand.java#L44) accepts at most one launch operation and holds the exclusive profile lock through the selected operation.
- [`AudattyLauncher.launch`](../../../app/src/main/java/cz/auderis/audatty/app/AudattyLauncher.java#L35) requires the Swing event dispatch thread, and [`SessionWorkspace.commitSelection`](../../../app/src/main/java/cz/auderis/audatty/app/gui/session/SessionWorkspace.java) stores deliberate session selection independently of the mounted main-window view.
- [`SessionWorkspace.activate`](../../../app/src/main/java/cz/auderis/audatty/app/gui/session/SessionWorkspace.java) guards dirty editors through the desktop wiring, and [`SwingSessionLifecycleDelegate.run`](../../../app/src/main/java/cz/auderis/audatty/app/gui/session/SwingSessionLifecycleDelegate.java) selects a terminal with keyboard activation disabled.
- [`SavedConnectionDesktopFlow`](../../../app/src/main/java/cz/auderis/audatty/app/gui/session/SavedConnectionDesktopFlow.java) requires a unique source-qualified target and rechecks the reviewed destination and inventory admission after confirmation.
- The main window sends each saved-workspace connection through the same individual review workflow.
- [`FileInventorySources.admits`](../../../app/src/main/java/cz/auderis/audatty/app/gui/connection/FileInventorySources.java#L106) requires the current, fresh generation for the declared source and path, and [`ConnectionGroupChange.preview`](../../../app/src/main/java/cz/auderis/audatty/app/gui/connection/ConnectionGroupChange.java#L56) rejects missing or ambiguous affected profile identities.
- `MainWindowFactory.savePreferences` rejects a stale settings baseline and publishes the candidate after the store accepts it.
- [`TerminalSessionCoordinator.installHandle`](../../../app/src/main/java/cz/auderis/audatty/app/session/TerminalSessionCoordinator.java) publishes only the current attempt, and [`SessionInputWriter.write`](../../../app/src/main/java/cz/auderis/audatty/app/session/SessionInputWriter.java) rechecks connection state and permission before sending queued bytes.
- Each [`SessionConnectionAttempt`](../../../app/src/main/java/cz/auderis/audatty/app/session/SessionConnectionAttempt.java) owns its [`ShellTimeoutProtection`](../../../app/src/main/java/cz/auderis/audatty/app/session/ShellTimeoutProtection.java), including prompt deadlines, input holds, and tmux cancellation continuations.
- A late cancellation completes its own attempt's cleanup, and only the owner of a terminal input block can release it.
- [`AppMcpSessionRegistry`](../../../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpSessionRegistry.java) admits one active client and session grant at a time and ties queued input to that same unexpired grant and current profile authority.
- [`McpSessionSemanticProjection`](../../../app/src/main/java/cz/auderis/audatty/app/mcp/McpSessionSemanticProjection.java) projects the observed session into the MCP semantic DTO.
- [`AppMcpSessionLifecycleService.submit`](../../../app/src/main/java/cz/auderis/audatty/app/mcp/AppMcpSessionLifecycleService.java#L76) serializes work through a bounded Swing queue and rechecks authorization before dispatch.
- [`TerminalSessionCoordinator.sendMcpPaste`](../../../app/src/main/java/cz/auderis/audatty/app/session/TerminalSessionCoordinator.java) uses terminal paste inspection, and `sendSensitiveTextOnEdt` clears encoded secret bytes and ends active raw capture on accepted sensitive input.
- [`SwingHostKeyPrompt.decide`](../../../app/src/main/java/cz/auderis/audatty/app/SwingHostKeyPrompt.java#L27) defaults first-use trust to cancellation, and [`reviewChange`](../../../app/src/main/java/cz/auderis/audatty/app/SwingHostKeyPrompt.java#L42) displays a blocked key change without replacing the saved key.

## Side Effects

- [`ProfileLock.acquire`](../../../app/src/main/java/cz/auderis/audatty/app/ProfileLock.java#L21) creates and exclusively locks the profile lock file, and [`AudattyModule.applicationSettingsStore`](../../../app/src/main/java/cz/auderis/audatty/app/AudattyModule.java#L76) and [`knownHostsStore`](../../../app/src/main/java/cz/auderis/audatty/app/AudattyModule.java#L83) bind the profile's settings and host-key files.
- [`WorkspaceBookmarks.save`](../../../app/src/main/java/cz/auderis/audatty/app/workspace/WorkspaceBookmarks.java#L50) and [`WorkspaceLayouts.save`](../../../app/src/main/java/cz/auderis/audatty/app/workspace/WorkspaceLayouts.java#L48) compare the current entry with the reviewed value under a file lock and publish the replacement atomically through [`ReviewedWorkspaceFile.replace`](../../../app/src/main/java/cz/auderis/audatty/app/workspace/ReviewedWorkspaceFile.java#L32).
- The `workspace` package owns profile and placement metadata, and `gui.workspace` owns the workspace review dialogs.
- The `launch` package owns validated connection and workspace launch intents used by workspace metadata and desktop startup.
- `MainWindowFactory.detachSession` moves the existing session view to a separate window and pauses viewport resizing during the move.
- [`SessionConnectionAttempt.start`](../../../app/src/main/java/cz/auderis/audatty/app/session/SessionConnectionAttempt.java) connects on a virtual thread, and [`SessionOutputQueue`](../../../app/src/main/java/cz/auderis/audatty/app/session/SessionOutputQueue.java) bounds the pending output it drains on the Swing event dispatch thread.
- `MainWindowFactory.retireSession` removes the session from MCP and closes its coordinator and detached window, then removes the tree row after cleanup succeeds.
- `MainWindowFactory.beginShutdown` locks the vault and coordinates settings, session, SFTP, forwarding, and MCP cleanup.
- [`SystemSleepCoordinator.suspend`](../../../app/src/main/java/cz/auderis/audatty/app/session/SystemSleepCoordinator.java#L94) locks the vault and suspends shell sessions, and [`finishWake`](../../../app/src/main/java/cz/auderis/audatty/app/session/SystemSleepCoordinator.java#L112) applies the configured reconnect policy.
- [`SftpTransferDialog`](../../../app/src/main/java/cz/auderis/audatty/app/gui/sftp/SftpTransferDialog.java) owns the copy queue, including retry and cancellation, and each [`SftpBrowser`](../../../app/src/main/java/cz/auderis/audatty/app/gui/sftp/SftpBrowser.java) owns its pane's navigation and asynchronous listing.
- [`SftpCopyWorkflow.prepare`](../../../app/src/main/java/cz/auderis/audatty/app/gui/sftp/SftpCopyWorkflow.java#L51) prepares and reviews a captured selection, checks listing freshness and pinned endpoints before enqueue, and retains only pinned endpoint authority for queued work.
- [`OperationDiagnostics.report`](../../../app/src/main/java/cz/auderis/audatty/app/diagnostics/OperationDiagnostics.java#L20) writes the operation, reason, and guidance to the application log and returns that guidance for display.

## Verification

- Run `bash ./gradlew :app:test` on Linux or macOS, or use `./gradlew.bat :app:test` on Windows, from the repository root.
