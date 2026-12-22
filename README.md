# Audatty

## System Overview

Audatty is a Java 25 desktop SSH terminal client with a Swing user interface.
It contains a custom terminal model/parser/renderer, Apache MINA SSHD shell-session wiring, Audatty-managed host-key
storage, and a left-docked tree connection manager for saved servers and active sessions.

The current implementation target is a secure, maintainable multi-session SSH terminal client with bounded automation
support.
TMUX-aware capabilities remain deliberately deferred until after stabilization, packaging, and operational maturity
work.

## Current Behavior

- **Session → Notify Me** and the session toolbar bell request one background alert.
  The watch can respond to OSC 99 notifications or renewed output after a quiet interval.
  **Notifications** in connection, group, and tag configuration overrides the defaults in **Audatty → Settings → Notifications**.
  **Session → Session Settings → Notifications** changes the resolved policy for the selected live session.
- **Tools → Tunnel Overview…** lists live SSH forwards with connected clients and directional payload totals.
  Use the overview to enable or disable a forward or go to its owning session.
- On a verified connection, **Session → Session Settings → Desktop Sudo** stages the optional sudo companion for review.
  A pending request opens that category when you open Session Settings for its marked session.
- The left-docked connection manager contains groups, saved servers, and active sessions.
- Use `Connections > Find Saved Connections` or `Ctrl+Shift+P` to search profile names, accounts, hosts, groups, and source labels.
  Use Up or Down to choose a result and Enter to open it.
  Use `View Details…` to inspect a match, `Reveal in Tree` to locate it, or `Open Session` to connect.
  The results distinguish saved Audatty profiles from OpenSSH profiles read at application startup.
  Open the profile's `Effective settings` tab to see where inherited and imported values come from.
- Browse the tree while a session is displayed, or use `Edit Profile…` to enter its editor.
- Open a saved profile with Enter, a double-click, or `Open Session`.
- Use the left workspace strip to hide or restore Connections, open Session Overview, or enter Compact Mode.
  Press `Ctrl+Shift+M` to restore the panels after entering Compact Mode.
  Use `View > Fit 80 Columns` to make room for a docked terminal at its current font size.
  When the header is narrow, use the ellipsis for session actions or open the input menu to read the complete destination.
- Open `Audatty > Settings` for application defaults, or select a profile and choose a category in its editor.
- Saved servers can be created, edited, duplicated, moved, deleted, and launched.
- Groups can be created, edited, duplicated, moved, and deleted.
- Authentication and terminal visual settings can be inherited through the group hierarchy.
- Password authentication uses transient sensitive-entry dialogs with a show toggle.
- In `Session > Input Sequences`, choose `Send One-Off Sensitive Text…` to send a value for the current attempt.
  Choose a purpose and explicitly remember a value to recall it on that connection for up to 15 minutes.
  Choose `Send Remembered Value` to release it, `Forget` to remove it, or `Lock all` to clear the cache.
  Audatty saves only the entry labels, and the remote application can still echo a sent value.
- Use `Tools > Credential Migration` to review legacy plaintext settings before replacing them.
- Saved servers can configure explicit shell anti-idle sequences; this is separate from SSH keepalive and is disabled by
  default.
- Saved servers can configure SSH protocol keepalive independently from shell anti-idle.
  Shell, SFTP, and diagnostic probes verify the selected destination and account on a separate SSH connection for each operation.
  Audatty authenticates with the credential selected for the profile.
  A matching OpenSSH rule that redirects the endpoint or requires a proxy stops the attempt and reports the reason in the application log.
- Saved servers can define local, remote, and dynamic SSH port-forwarding rules that start with the session.
- `Tools > Named Tunnels` starts an enabled profile rule in its own SSH connection and shows when the tunnel is ready or stops.
- Select a ready local tunnel to review an HTTP or HTTPS endpoint before opening it in the browser.
- `Tools > SSH Host Pins` shows the endpoints and fingerprints saved in the active profile.
- Open SFTP from a connected session to browse its files on the left and either the local computer or another connected session on the right.
  The session's SFTP button shows when the workspace is active and switches it between a translucent terminal overlay and the separate window.
  Use the session menu or Ctrl+Shift+S when the toolbar is hidden.
  Both modes retain the selected endpoints, folders, and transfer queue.
  Each pane has a toolbar, a filename filter, and sortable file details.
  File icons indicate type, and recent timestamps show a circle for the first hour or a half-circle for the remainder of the first 24 hours.
  The Permissions column highlights files that appear inaccessible to the current account when the listing provides enough information.
  Sizes sort by byte count and display in binary units for larger files.
  The default permission sort prioritizes owner, group, and other read bits, then execute and write bits.
  Remote panes show a profile icon and use the profile's own enabled border color or the environment color.
  Select files or directories and press F5 to review a copy to the other pane.
  The review shows the source and destination and offers Skip, Replace, and Keep both for conflicts, plus a text comparison for small UTF-8 files.
  The dialog queues copies and reports progress, cancellation, and retryable items.
  SFTP opened from a saved profile uses the local computer on the right.
  Each pane supports directory history and bookmarks, and linked browsing follows the same relative path on both sides.
  Local and saved-profile endpoints remember their last successfully loaded directory.
  Use **Actions** on a remote pane to review a new folder, rename, move, or delete.
  A move or rename checks for an existing destination before issuing the server request.
  SFTP servers can still race with a concurrent filesystem change during path-based operations.
  Use **View** or F3 to read up to 256 KiB of remote UTF-8 text without downloading a local file.
  Transfers and confirmed file operations show a completion notice after at least 10 seconds of execution time.
  Drag a single remote file row onto the local download drop zone to copy it to the listed local directory without overwriting an existing file.
  SFTP opened from the Session Inspector can review a recent directory from that live SSH session before navigating there.
  Downloads stage complete bytes inside the selected local directory and publish them under one platform-safe name.
  Without overwrite, an existing file is preserved even if it appears during the download.
  Use a trusted local directory and filesystem that supports atomic replacement or exclusive hard-link creation for the selected overwrite mode.
  Keep the selected directory in place while a download runs so Audatty can remove its staging file if the transfer stops.
- Saved servers expose MCP through coarse access presets: off, read-only, or control and probes.
- Disconnect, reconnect, close, copy, paste, and special-key actions apply to the session displayed in the main window.
  Its name appears in the session commands, and its row in the connection tree is bold.
- After a failed first connection, Retry or Reconnect uses the current profile and asks for credentials again if they are needed.
  If the destination changed, a new session replaces the failed one.
  Connections through a reviewed SSH route must be reviewed again.
- Exit and the window close button use the same confirmation when sessions are open or still closing, or when SFTP operations are active.
  Audatty cancels active SFTP transfers and waits for transfer cleanup and terminal sessions to finish closing.
  If it takes more than 15 seconds, Retry keeps waiting for the same cleanup.
  Closing an SFTP dialog with pending jobs asks for confirmation and then cancels the remaining work and cleans up unfinished file stages.
- Active session close asks for confirmation when the session can still disconnect.
- `Session > Command Editor` opens a local modeless editor that shows its target session above the draft.
  Editor sends skip paste review because you submit the text explicitly from the editor.
  `Send + Enter` sends Enter after the text and any bracketed-paste closing marker.
- `Session > Input Sequences` manages persisted manual snippets and replays them to the target displayed in the dialog using the paste policy.
- In the main workspace or a detached session window, tap **Esc** twice to focus the visible terminal, or tap **Shift** twice to open **Omni-command**.
- With the terminal focused, tap **Esc** twice to clear its selection.
- Use **Session → Selection → Clear** or **Select previous** to clear or restore the last selection in that terminal.
- Right-click the terminal and choose **Use capture** to open Capture Terminal at the current selection.
- Choose **Line** or **Block** in the capture dialog to sample the same endpoints in either mode.
- Both gestures use **Settings → System → Double-tap interval (ms)**, which defaults to 250 ms.
- Type `.` to switch to an open session or `+` to find a saved sensitive snippet for the connected session shown in the palette.
- Use the arrow keys to choose a result.
- For a snippet, **Enter** sends the stored text and **Shift+Enter** also sends a terminal Enter.
  In either dialog, choose `Use Selected Session` after switching sessions or reconnecting to change the target.
- Use `Alt` with mouse selection for a rectangle or `Ctrl+Shift` with the arrow keys to extend a keyboard selection.
- `Session > Capture Terminal` previews the selection, viewport or bounded scrollback before copying or exporting it as plain text or HTML.
- `Session > Command History` can locate command and output ranges when the remote shell explicitly emits OSC 133 markers.
- In `Session > Shell > Target Server Snippets…`, choose `Enable AudaTTY Shell Integration` to add the integration to the current Bash 5.1+, Zsh, or fish shell while keeping its prompt.
- Review and send the snippet in Command Editor, then change directories or run a command to see the results in `Session Inspector` and `Command History`.
- `Review Terminal Directory` in SFTP can use a fresh directory report whose hostname matches the SSH target.
  See [shell integration](doc/tty/terminal-emulation.md#shell-integration) for marker ordering and retained-history limits.
  `Session > Find Across Sessions` searches recent retained lines and session names and opens the matching location.
  Missing markers or terminal changes can leave a range unavailable, in which case use manual selection.
- `Session > Session Inspector` opens a live inspector showing the connection and shell observations with their source and time.
  Review a recent shell-reported directory before opening SFTP there, or open SFTP with manual navigation.
- `Connection > Connection Probes` runs explicit read-only checks on a reviewed profile over a separate SSH connection and compares checked facts with recent observations.
- `Connection > Canary Probes` runs one fixed read-only probe on two to four explicitly selected saved profiles with pinned SSH host keys.
  Choose the canary, review the command and target order, and run the canary.
  A verified result allows you to approve the remaining profiles, which run one at a time.
  A failed or uncertain result, a changed profile or pin, or cancellation stops the run and leaves later profiles unstarted.
- `Tools > Export Incident Evidence` previews evidence selected from the active session and saves it as a local text file.
  Review the automatic redactions and use `Redact Selection` to remove any remaining private information before saving.
  Terminal excerpts are unavailable after reconnecting or sending sensitive text because the terminal can retain earlier output.
- `View > Presentation Mode` opens an inert larger-text mirror of the selected active session.
- Terminal preferences include font, cursor style, font rendering, scrollback, paste policy, border, and tint.
- Dark mode is the fixed default theme for now.
- Multiline paste can be confirmed, rejected, or sent immediately according to preferences.
- Bracketed paste is honored when the remote application enables it.
- Truecolor SGR and xterm SGR mouse reporting are supported for mouse-aware TUI applications.
- Xterm-style modified function/editing keys and application keypad mode are supported.
- `Session > Shell > Send Special Keys To Server` toggles cursor, navigation, and function key routing.
- Terminal semantic snapshots track advisory shell state, current directory, terminal modes, selected status, local
  actions, and redacted diagnostics.
- OSC 52 clipboard requests require explicit local approval and are logged without clipboard payloads.
- OSC 8 HTTP/HTTPS hyperlinks require explicit Ctrl-click activation and confirmation.
- Common connection failures are mapped to user-facing diagnostics.

## Build And Run

For automation and coding-agent runs, ask AudEnv first with `audenv recommend build --project .` or
`audenv recommend test --project .`.
Prefer `project-compact:` recommendations when listed; they keep console output short and write full logs locally.

- Build and test: `.\gradlew.bat build --quiet --stacktrace`
- Run SSH container integration tests: `.\gradlew.bat :ssh:integrationTest --quiet --stacktrace` (requires Docker)
- Run real TUI acceptance: `.\gradlew.bat :ssh:tuiAcceptanceTest --quiet --stacktrace` (requires Docker)
- Run the Find dialog acceptance on a desktop: `.\gradlew.bat :app:swingAcceptanceTest --quiet --stacktrace`
- Measure sustained synthetic terminal output on a visible desktop without a network session: `.\gradlew.bat :app:swingAcceptanceTest --tests '*SustainedOutputAcceptanceTest'`.
  The test records delivery duration, a 10 ms EDT heartbeat sample count and p50/p95, and inbound, capture, and rendered high-water marks in the Gradle test report.
  Timing is informational by default; add `'-Paudatty.sustained.strict=true'` in PowerShell to enforce the local p95 target of 100 ms.
- Run the application: `.\gradlew.bat :app:run --quiet --stacktrace`
- Each `:app:run` launch uses a private runtime copy so rebuilding cannot invalidate loaded classes.
- Restart that instance to pick up a new build.
- Run the terminal simulator: `.\gradlew.bat :terminal:sim:run --quiet --stacktrace`

The SSH gates require Docker and fail if the four Bash/Zsh authentication cases or the four Vim/less/htop/tmux cases do not execute.
They use a disposable local SSH server and synthetic data.
On Linux invoke the wrapper with `bash ./gradlew :ssh:integrationTest :ssh:tuiAcceptanceTest`.
The Swing acceptance task needs a display and exercises the production Find dialog.
The ordinary Swing tests cover synthetic keyboard events, selection, clipboard routing, alternate screens, and live-tail behavior.
Synthetic AltGr events do not establish native Czech keyboard-layout behavior.

The GitHub Actions workflow runs the JDK 25 Windows build, desktop Find acceptance, distribution install and launcher smoke test with a fresh profile, plus the two Docker gates on Linux.
On Windows, run `.\gradlew.bat :app:windowsAppImage` to build `app/build/windows-app-image/Audatty/Audatty.exe` and its bundled Java runtime.
Run `.\gradlew.bat :app:windowsAppImageSmoke` to verify the packaged launcher with a fresh profile and without `JAVA_HOME`.
Help topics live in `app/src/main/help`, and the build bakes them into HTML and bitmaps with `:app:bakeHelp` as described in [ADR 0030](doc/adr/0030-baked-help-content.md).
Add built-in media to `app/src/main/resources/cz/auderis/audatty/app/media/` so the application JAR carries it into both distributions.
Help → Audatty Help opens the topics in a searchable window that stays usable beside dialogs.
F1 and the Help buttons open the topic of the current screen, and Ctrl+Shift+H does the same from a focused terminal, where F1 goes to the server.
Help → About Audatty shows the terminal cat, version, UTC build date, Auderis website and offline library license list.
Keep the credits in `AboutPanel` aligned with runtime dependencies when updating libraries.
Desktop windows select an icon for their display scale.
The Windows app image embeds the icon in `Audatty.exe`.
For shortcuts to the portable scripts, use the ICO or ICNS file in the distribution's `icons` directory.
When starting Audatty, pass `--open server:SOURCE:PROFILE` or `--open audatty://connection/v1/server:SOURCE:PROFILE` to review a saved connection.
Pass `--workspace "NAME"` to review the saved connections in a named workspace.
Use **Audatty → Save Workspace…** to remember open saved connections and optionally include their window arrangement.
Open a workspace from the startup pane or **Audatty → Open Workspace…** to review its connections individually.
Use **Manage Workspaces…** in the same menu to rename or delete profiles.
The build verifies dependency checksums in `gradle/verification-metadata.xml`; verify new checksums against the configured repository before committing a dependency update.
To check a Corusco release candidate before publication, supply `-PcandidateCoruscoVersion=VERSION -PcandidateCoruscoRepository=URI` to `build :app:swingAcceptanceTest` on a test desktop.
Record the candidate artifact checksums in the test checkout's verification metadata before running the consumer check.
For a local Windows launcher smoke test, set `JAVA_OPTS` to `-Duser.home=<fresh-directory>` and run `app\build\install\app\bin\app.bat --smoke-test` after `:app:installDist`.
Audatty permits one desktop or smoke-test instance per profile directory (`~/.audatty`); another instance reports that the profile is already in use.
The profile lock is released when the application finishes closing.

On a first SSH connection, compare the displayed key type and SHA-256 fingerprint with a trusted source before selecting **Trust and Save**.
**Cancel** is the default and closing the dialog leaves the server untrusted.
If a saved host key changes, Audatty shows both keys, rejects the connection, and keeps the original pin.
Contact the server administrator to verify the change before making any trust-store changes.
The profile's `known_hosts` file accepts legacy Audatty pins and stores new IPv6 destinations as `[address]:port`.
If the file is unreadable or contains invalid or conflicting pins, verification is blocked until the file is repaired or restored from a trusted copy.

## MCP Endpoint

Audatty includes an optional local MCP endpoint for read and bounded control integration.
It is disabled by default.
Enable it in `Audatty > Settings > AI Access`, then restart the application.

The default streamable HTTP endpoint is `http://127.0.0.1:37701/mcp`.

The MCP surface exposes application status, MCP capability coverage, MCP-enabled saved-server summaries, active-session
summaries, semantic snapshots, diagnostics, terminal-health summaries, presentation status, structured diagnostics logs,
terminal control grants, terminal input tools, session lifecycle tools, and read-only no-PTY probe tools.
Saved servers opt in through the profile's `AI Access` category.
Saved servers must use a control-and-probes preset before MCP clients can request terminal control or run probes.
The reviewed preset requires local submission of staged commands.
MCP clients can read owner-scoped command receipts and request bounded, operator-approved evidence.
See [the MCP server guide](doc/components/mcp/server.md) for profile and tool behavior.
The current preset applies to sessions already open, and downgrading it cancels queued MCP control actions.
Closing or reconnecting a session requires an active control grant for that session.
The MCP diagnostics log contains connection state changes for currently visible sessions.
Credentials, private key paths, raw terminal contents, raw probe output, and scrollback are not exposed.

## SSH key enrollment

Open **SSH Key Enrollment…** from the saved server's **Main** tab to review the host, port, and account.
Choose one supported private key file or generate an Ed25519 key in a new owner-only local file.
Generated files have no passphrase, and Audatty refuses generation if it cannot establish owner-only access.
Give the displayed public key to the server administrator or install it through the account's approved process.
Keep existing access until **Verify Login** succeeds using the selected key and the saved SSH host pin.
Direct remote installation and rotation require a qualified server backend that can enforce ownership and an atomic revision check.

## Reviewed SSH routes

Use **Open via Route…** in a saved server's **Main** tab to review a named direct path or an ordered chain of up to four SSH bastions.
Choose a distinct private-key file as needed for each bastion and enter the fingerprint of each endpoint's existing host pin.
The final review shows the entire route in connection order before opening the shell.
The route is approved for one connection attempt.
A new attempt requires another review.

## Subdirectories & System Boundaries

- [`app`](./app/README.md) provides the Swing entry point, main window bootstrap, Guice assembly, menus and actions, preferences UI, connect UI, and session orchestration.
- [`terminal`](./terminal/README.md) groups the terminal model, Swing component, and developer simulator.
  - [`terminal:core`](./terminal/core/README.md) implements the protocol-independent terminal model, parser, screen state, and scrollback.
  - [`terminal:swing`](./terminal/swing/README.md) supplies the Swing terminal component and input mapping.
  - [`terminal:sim`](./terminal/sim/README.md) provides developer-only terminal simulation and capture as a standalone application.
- [`ssh`](./ssh/README.md) owns Apache MINA SSHD integration, shell lifecycle, authentication, and host-key policy.
- [`settings`](./settings/README.md) owns the JSON settings model, mapper, and local settings store.
- [`mcp`](./mcp/README.md) groups the MCP interfaces, code generation, and local server.
  - [`mcp:api`](./mcp/api/README.md) defines annotations, DTOs, runtime contracts, and generated-contribution contracts.
  - [`mcp:processor`](./mcp/processor/README.md) generates MCP endpoint contributions at compile time.
  - [`mcp:server`](./mcp/server/README.md) provides the local MCP HTTP endpoint, authorization checks, protocol handling, and endpoint registry.
- `support:test-utils` supplies shared deterministic test helpers.

Architectural decisions are recorded under `doc/adr/`.
Package interfaces and invariants are indexed under [Component Contracts](./doc/components/README.md).

## Global Invariants

- `terminal:core` owns parser and screen state independently of Swing and SSH transport. [Module build](./terminal/core/build.gradle)
- The SSH transport constructs a connection binding only for an accepted host key. [`SshConnectionBinding`](./ssh/src/main/java/cz/auderis/audatty/ssh/SshConnectionBinding.java)
- MCP operations reach the desktop through application-owned sources and contributions, with control grants checked by the session registry. [Application package contract](./doc/components/app/README.md)

## Global Side Effects

- The desktop locks the profile while running and the settings store and host-key store persist local profile data. [Application module](./app/README.md) [Settings module](./settings/README.md) [SSH module](./ssh/README.md)
- The SSH module opens authenticated connections for shell, forwarding, SFTP, and probe operations. [SSH module](./ssh/README.md)
- Desktop startup configures the application diagnostic sinks and can start the local MCP HTTP endpoint when it is enabled. [Application module](./app/README.md) [MCP server](./mcp/server/README.md)

## System Verification

From the repository root, run `bash ./gradlew test` on Linux or `./gradlew.bat test` on Windows.
See [Build And Run](#build-and-run) for AudEnv and the separate desktop and SSH acceptance targets.
