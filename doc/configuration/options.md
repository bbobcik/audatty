# Audatty Configuration Options

## Status

Draft reference for Phase 3 configuration review.

## Purpose

This document inventories available configuration options in an editable format.
Each option is listed as its own subsection so we can annotate it with UI
placement, inheritance, validation, and open design questions.

## Inheritance Model

Configuration scopes:

- Application: global defaults, source declarations, and compatibility fields from earlier phases.
- Internal group: Audatty-owned organizational node under the internal source root or another internal group.
- Virtual group: externally-owned source node such as `~/.ssh/config`.
- Internal saved server: Audatty-owned reusable SSH endpoint under an internal group.
- Virtual saved server: externally-owned SSH endpoint with read-only connection fields and optional Audatty overlays.
- Active session: runtime-only terminal session under a saved server.

For inheritable settings, the effective value is resolved in this order:

1. Saved-server value.
2. Direct parent group value.
3. Ancestor group values, walking toward the root group.
4. Application default.

Saved-server-only settings do not inherit.
Virtual saved-server connection fields are owned by their external source.
Audatty-owned overlays may still inherit or override settings when the settings group allows virtual-server scope.

## General

### Application Name

- Appears in: Application.
- Code field: `ApplicationSettings.applicationName`.
- Inherited: No.
- Validation: Required, non-blank.
- Current default: `Audatty`.
- UI section: Fixed application identity.
- Notes: The application name is fixed and is no longer user-editable.

### Connection Tree

- Appears in: Application.
- Code field: `ApplicationSettings.configurationTree`.
- Inherited: No.
- Validation: The tree has a positive version and at least one internal source root.
- Notes:
    - The legacy `ApplicationSettings.rootGroup` JSON shape remains readable for migration.
    - New saves write the versioned `configurationTree` shape.
    - Active sessions are runtime-only and are not written into this tree.

### Configuration Sources

- Appears in: Application.
- Code field: `ConfigurationTree.sources`.
- Inherited: No.
- Validation: Null or empty sources become the default internal source.
- Current default: Audatty internal source and enabled OpenSSH config source declaration.
- Notes:
    - Internal sources are Audatty-owned and fully editable.
    - Virtual sources are externally-owned and provide read-only connection fields.
    - Select the OpenSSH source in the connection tree to set `uiLayoutSettings.showFirstOpenSshAliasOnly`.
    - It defaults to `false`, which shows all aliases.
    - Setting it to `true` shows the first literal alias per `Host` entry in the tree.

### Configuration Source Type

- Appears in: Application, Group.
- Code fields:
    - Source: `ConfigurationSourceSettings.type`.
    - Group: `ConnectionGroup.sourceType`.
- Inherited: No.
- Values: `INTERNAL`, `SSH_CONFIG`, `FILE_INVENTORY`.
- Current default: `INTERNAL`.
- Notes: `SSH_CONFIG` represents server definitions loaded from the OpenSSH client configuration file.
- Open **Copy to Local Profile…** on an OpenSSH profile or a current file-inventory profile to choose a local group and name.
- The new profile has its own identity and starts with AI access off.

### Read-Only File Inventory

- Open Connections → File Inventory to choose one UTF-8 JSON file, refresh its profiles, or disable the source.
- Audatty stores the enabled declaration and absolute `location` in its own settings.
- The file uses `schemaVersion: 1` and a `profiles` array.
- Each profile supplies a distinct `id`, a `name`, a `host`, and a numeric `port`.
- Optional fields are `account` and `metadata`, which can carry the registered inventory facets.
- Leave `account` out to use the local account name shown during connection review.
- The reader limits input to 4 MiB and 10,000 profiles.
- Fix listed file or metadata problems at the source, then select Refresh.
- The last successful snapshot can be browsed while the file is unavailable, with its last read time shown.
- Connecting requires a current snapshot and uses the normal direct SSH authentication and host trust flow.
- Tags, views and favorites stay in local Audatty settings and remain available when the same source profile returns.

### Virtual Server Overlays

- Appears in: Virtual saved server.
- Code field: `ConfigurationTree.virtualServerOverlays`.
- Inherited: No.
- Validation: Source id and server key are required.
- Current default: empty list.
- Notes:
    - Overlays store Audatty-owned settings for externally-owned servers.
    - Overlays do not mutate `~/.ssh/config`.
    - Overlay settings include presentation title, terminal preferences, MCP access preset, anti-idle, SSH keepalive,
      and port forwarding rules.

### Connection Tags

- In the Connections tree, colored tag icons follow the connection or group name.
- Hover over an icon to see its tag name.
- Open Connections > Tags > Manage Connection Tags to browse the current hierarchy.
- Each tag shows how many connections and groups carry it directly, and selecting it lists them.
- Rename or Recolor changes the name, color and platform, and Nest Under reviews affected profiles and views before saving.
- A tag can carry an optional platform (`TagDefinition.platform`) with an `id` and an optional `version`.
- Platform IDs are `debian`, `ubuntu`, `rhel`, `fedora`, `suse`, `alpine` and `arch`.
- Versions are a major number for Debian, RHEL family and Fedora, year and month for Ubuntu, major and minor for Alpine, a major number or `tumbleweed` for SUSE, and none for Arch.
- An unknown ID or malformed version loads and saves as written, and an older Audatty version drops the platform when it saves.
- The platform supplies `platform_` snippet variables, which rank below saved connection, group and tag values and the `.env` file, and above application values.
- Use Connections > Tags > Edit Selected Tags to tick the tags of the selected connections or groups.
- The dialog shows current and inherited assignments, and nothing changes until you choose Save Tags.

### Configuration Scope Sets

- Appears in: Application, Group, Saved server, Active session.
- Code field: `ConfigurationScopes`.
- Inherited: No.
- Validation: Scope-set helpers return immutable sets.
- Current sets: application only, session only, groups, internal groups only, virtual groups only, servers,
  internal servers only, virtual servers only, all scopes, and all scopes excluding virtual servers.
- Notes: Modular settings groups use these sets to describe applicability without embedding source-type checks in Swing
  panels.

### Connection Tags, Saved Views, And Favorites

- Storage: `ConfigurationTree.organization` in local settings.
- UI: Find Saved Connections → Filters & Views, and Connections → Tags.
- Saved views store a named filter with a stable ID.
- The finder applies fuzzy text search, requires every included tag or predicate, and rejects profiles matching an excluded tag or predicate.
- Selected sources and selected groups are alternatives within their respective filters.
- Exact profile selections and favorites use both the source ID and profile ID.
- Unavailable favorites keep their original identity and can be reviewed from Favorites.
- Tags attached to a group also match its descendant profiles.
- A profile tagged with a child tag matches filters for its ancestors.
- Tag Relationships previews the profiles and saved views affected by a change of parent.
- Delete a referenced tag or predicate by replacing or removing each dependent clause, or by deleting its dependent saved view or predicate.
- Child tags can move to another parent or to the top level when their parent is deleted.

### Inventory Facets

- UI: Find Saved Connections → Filters & Views → Edit Filters → Facets.
- `inventory.environment` accepts one of `UNSPECIFIED`, `DEVELOPMENT`, `TEST` and `PRODUCTION`.
- `inventory.site` accepts one nonblank value.
- `system.role` accepts an unordered set of nonblank values.
- Use the Unset, Unknown, Fresh or Stale state to filter by freshness or availability.
- Fresh or stale conditions can also select a specific value.
- The value field accepts `env::prod`, `site::Prague` and `role::database` shorthand.
- An operator's environment classification takes precedence in the default environment facet, while the source value retains its own origin and freshness.
- Connection opening and production paste enforcement continue to use their existing settings and operator classification.

### UI Layout Settings

Use View > Session Overview or Ctrl+Shift+O to preview open sessions.
Use Session > Session Inspector for the active SSH server identification, negotiated algorithms, and advertised negotiation markers.
In an SFTP remote pane, **Protocol…** shows the SFTP version and extension names reported by the last successful directory listing.
**Back** and **Forward** follow each pane's successful directory visits.
Use **Bookmarks** to save a single folder or both loaded folders, and **Link browsing** to follow the same relative path in the other pane.
Audatty remembers the last successfully loaded directory for Local and for each saved-profile endpoint.
A paired bookmark uses the two currently selected endpoints and shows up when both match.
Transfers and confirmed file commands show a completion notice after at least 10 seconds of execution time.
SFTP shows the result in its workspace and uses the configured Windows taskbar flash when Audatty is in the background.
Choose a session with the arrow keys and activate it with Enter.
Escape closes the preview and returns to the previous workspace.
The left toolbar includes the workspace, connection, and tree-editing commands.
Use View > Compact Mode or Ctrl+Shift+M to hide the toolbar, Connections, and the status bar.
Use Connections, Status Bar, and Session Toolbar in the View menu for individual visibility toggles.
Use View > Session Toolbar to show or hide session actions in terminal headers.
The header hides those actions automatically when the terminal is too narrow.
Session toolbar tooltips and the Session menu show the keyboard shortcuts, which work in both window types.
The session toolbar groups work tools, session monitoring, connection control and window commands, in that order.
Narrow terminal headers move commands into the overflow menu from the end of that order.
Disconnect asks for confirmation from the toolbar, menus and shortcuts, and Close Session asks while a connection is active.
Tree-editing buttons stay on the toolbar when Connections is hidden and become available again when the tree is visible and the selection supports them.
Use Audatty > Settings > Workspace to save the normal workspace's panel visibility, tree expansion preference, and OpenSSH alias display.
Toggling Compact Mode off restores the prior visibility settings and divider position.
View > Fit 80 Columns narrows the visible Connections panel only as much as the active docked terminal needs.
The command uses the current font, padding and scrollbar and reports the available columns if the window is too narrow.
Hiding and showing Connections restores the saved divider position unless you drag the divider to choose a new one.
Ctrl+Shift+L shows and focuses the connection tree.
Audatty remembers the normal bounds of the main window and Session Overview in logical display coordinates.
It restores the main window's maximized state and fits both windows to the usable display area.
If a remembered display is unavailable, Audatty centers the window in the primary work area.
Use **Session → Move Session to Separate Window** to place an existing terminal on another display.
Closing the separate window returns the live terminal to the main window.
Use **Audatty → Save Workspace…** to name terminal roles and optionally save the windows, divider, and visible controls.
Use **Manage Workspaces…** to open, rename, or delete a workspace.
Opening a workspace from the startup pane, Workspaces menu, or `--workspace` launch option reviews each connection and reports missing or declined roles.
Startup restores the anonymous layout for the current monitor setup and opens zero SSH connections through that restore.
Without a loaded named layout, Audatty remembers the current anonymous arrangement automatically.
When a named layout is loaded, switching monitor setups keeps the previous arrangement in memory.
Use **Save Workspace…** to commit the current and cached arrangements for that profile.
Use **Save Workspace As…** to capture the current sessions in a different profile while a named layout is loaded.
SFTP and Terminal Capture remember their window positions and sizes separately for each monitor setup.
Use **View → Reset Window Positions** or Ctrl+Shift+F12 from a focused Audatty window to bring off-screen windows back into view.

- Appears in: Application.
- Code field: `ApplicationSettings.uiLayoutSettings`.
- Inherited: No.
- Validation: Missing or invalid dimensions use default main-window size and divider values.
- Current default: main window `1100x720`, connection manager divider `246`, no remembered expansion state, and
  selected node `application`.
- UI section: Implicit main-window layout state.
- Notes:
    - The application persists this automatically and does not expose dedicated preference controls.
    - Remembered expansion and selection use stable connection node keys rather than Swing row numbers.
    - Runtime active-session keys are not restored as durable selected nodes.

### Double-tap Interval

- UI section: Settings / System / Double-tap interval (ms).
- Default: 250 ms.
- Valid range: 1 to 5,000 ms.
- Applies to Esc and Shift gestures in the main workspace and detached session windows.

### System Sleep

- JSON path: `systemPreferences.wakePolicy`
- Default: `REMAIN_DISCONNECTED`
- Other values: `IF_IP_UNCHANGED` and `ALWAYS`
- UI section: Settings / System
- Audatty closes active terminal SSH connections when the desktop delivers a system sleep event.
- `IF_IP_UNCHANGED` compares the active local IPv4 and IPv6 addresses before sleep and after wake, excluding loopback and link-local addresses.
- If either address snapshot is unavailable, the affected sessions stay disconnected.
- `ALWAYS` attempts to reconnect eligible sessions after wake even when the address set changes.
- Automatic reconnect uses an existing direct key-file configuration and configured host trust.
- Sessions that need a password, interactive agent approval, a key passphrase, or a reviewed route need a manual connection.
- Automatic connection failures appear in the session status and logs without opening a dialog.

### Command History Timestamp Colors

- JSON path: `systemPreferences.commandHistory`
- UI section: Settings / System
- Each category has a `color` in `#RRGGBB` format and `codes` as a comma-separated list of integers or inclusive ranges from 0 to 255.
- An empty code list disables that category.
- The first matching category sets the timestamp color.
- The defaults are amber for `3` and red for `128-255`.
- The exact timestamp tooltip uses the system formatting locale and time zone.

### MCP Settings

- Appears in: Application.
- Code field: `ApplicationSettings.mcpSettings`.
- Inherited: No.
- Validation: Null becomes default MCP settings.
- Current default: disabled, loopback bind address, port `37701`, and approval-dialog authorization.
- UI section: Application preferences / AI integration.
- Notes: Initial implementation exposes application status only.

### Session notifications

Use **Audatty → Settings → Notifications** to set the default trigger, activity policy, silence threshold, acknowledgement interval, and alert effects.
Open **Notifications** in a saved connection or group editor, or select a tag in **Connections → Tags → Manage Connection Tags**.
A connection policy takes precedence, followed by the nearest group override, the highest-ranked matching tag with an override, and the application defaults.
Matching tags use the same ordering as input sequences, including inherited group tags and tag parents.
Use **Use Inherited Policy** to remove an override.
The defaults are either trigger, changed terminal content, a 30-second quiet interval, and 15 seconds of foreground acknowledgement.
Windows taskbar flash and the Connections icon are enabled initially.
**Choose Sound…** offers **None**, **Default**, and **Custom**, with a file chooser for WAV, AIFF, and AU and a Play button for audible choices.
Use **Session → Session Settings → Notifications** to override the resolved policy for the live session.
**Notify Me** arms a single alert without changing focus.
The icon becomes subdued when the terminal comes to the foreground and clears on accepted keyboard input or after an uninterrupted acknowledgement interval.
Leaving early resets that interval, and rearming clears the marker immediately.

### Desktop sudo

On a verified live connection running Bash or Zsh, open **Session → Session Settings → Desktop Sudo** and choose **Set Up Desktop Sudo…**.
The optional companion needs Python 3, a home directory that only the SSH account can modify, and an SSH server that allows a second session channel on the same transport.
The companion creates a private directory under that home and removes the connection's helper when its channel closes.
Review the shell activation before sending it.
When sudo requests a password, open **Session Settings** for the marked session and choose **Review Sudo Request…** under **Desktop Sudo**.
Check the displayed SSH account and endpoint, then enter a one-time password or deliberately choose a saved vault value.
A request expires after 60 seconds and closes when its SSH connection ends.
Use `command sudo` in Bash or Zsh for ordinary terminal sudo.
**Stop Desktop Sudo** in that category closes the companion and restores terminal sudo for the installed wrapper, and `unalias sudo` removes the shell alias.

### Runtime tunnel management

Open **Tools → Tunnel Overview…** from any workspace.
The table includes forwards owned by open terminal connections and independent Named Tunnels.
The counts describe connected forwarding channels and payload transferred in each direction between the listening endpoint and destination.
The summary above the table totals tunnels, connected clients, and payload in each direction across the listed forwards.
Disable asks before disconnecting active clients, then stops that single forward.
Enable on the same row reuses the owning SSH transport and retains the directional totals.
These controls belong to the live connection and settings still govern startup on the next connection.
Choose **Go to session** to open the owning terminal.
An independent named tunnel has its own connection.

### Session Input Mode

- Open the input icon menu in the session title to enable all input or disable keyboard input, mouse input, or both.
- This applies to direct terminal input from the selected devices and keeps local copy, selection, scrollback, and Audatty shortcuts available.
- Command Editor, saved sequences, and sensitive sends use their dedicated send paths.
- The mode follows the live session across reconnect and detachment, and a new session enables both devices.

### Input Sequences

- Open **Settings > Input Sequences** for the application catalog.
- Open the **Input Sequences** tab in a group, connection, or the tag manager to edit entries owned by that scope.
- Use **Save Entry** to save a sequence directly from its tab.
- An OpenSSH connection stores private entries in its Audatty overlay.
- For a name shared by multiple scopes, the connection wins, then the closest group, the best matching tag, and the application.
- Tags rank by direct membership, distance, and stable tag ID.
- **Session → Input Sequences** shows each winning entry and its origin for the bound session.
- Choose **Send** to insert a saved sequence or **Send + Enter** to insert it and submit it to the shell.
- Normal sequence bodies are stored in settings and support unsaved replay edits and the existing paste review.
- Normal sequence bodies and Command Editor use the same monospace editor with line numbers and undo.
- The editor's **Tools** menu offers line ending conversion, whitespace cleanup, Base64, character encodings, and local text file open and save.
- **Review Paste** shows the text and current warnings before sending a paste that requires confirmation.
- You can edit the draft there or use **Paste Options** to trim its final line break, paste line by line, or open it in Command Editor.
- Edits made during paste review do not change your clipboard or a saved sequence.
- Editor character encodings apply to Base64 and local files, while terminal text is always sent as UTF-8.
- Use `${text:name}` for a POSIX shell argument, `${word:name}` for a restricted unquoted word, or `${integer:name}` for an integer.
- Enter parameter values at replay and review the expanded text and target before sending.
- A sequence that is not Sensitive can use snippet expressions such as `@@{platform_ssh_unit}@@`.
- They resolve for the profile of the target session without `.env`, and `audatty_shell` is not available.
- A variable without a value or default stops the send with `SEQUENCE_VARIABLE_UNSET`, and `\@@{` sends `@@{` as text.
- Declare stored credentials or other secret values as **Sensitive** when creating the entry.
- A Sensitive entry stores a reference to the local PIN-protected vault in settings.
- The picker can filter to Sensitive entries, set a missing value, and send one-off sensitive text.
- The application catalog includes legacy saved sequences and sensitive labels after upgrade, retaining the original vault references.

### Presentation Settings

- Appears in: Application.
- Code field: `ApplicationSettings.presentationSettings`.
- Inherited: No.
- Validation: Null becomes default presentation settings.
- Current default: title font `Monospaced` Bold, title size `28`, terminal-derived title colors, special-key overlay
  disabled.
- UI section: Application preferences / Presentation.
- **Choose** opens the font dialog with family, style, and point size.
- The selected title face is stored in `PresentationSettings.titleFontFace`.
- Notes:
    - These settings control presentation title rendering and whether invisible special keys are shown as transient
      overlays.
    - The presentation window remains a single shared window.
    - On opening, it sizes itself to the source grid and available display area, aiming for text about 25% larger.
    - Resizing the mirror fits the full grid without changing the SSH terminal size.
    - The grid is centred, and any unused space is a matte shaded from the terminal theme.
    - After resizing, and when the source grid changes, the window shrinks around the grid.
    - It grows back up to the last size chosen by the presenter, never beyond it.
    - Maximized windows and windows spanning a full side of the screen keep their size.

### Sensitive Text Vault

- Create a **Sensitive** entry in an Input Sequences catalog to save its value.
- Create a PIN of 2 to 32 digits on first use, and enter it again on the first vault access after locking or restarting the application.
- Windows vault files are also protected for the Windows user account that created them.
- **Lock Vault** locks on demand, and Audatty also locks when it detects a Windows workstation lock or exits.
- Choose the entry in **Session → Input Sequences** and press **Send** to use the saved value.
- Choose **Send One-Off Sensitive Text…** to send a value without saving it.
- Use **Tools > Credential Migration** for legacy settings with saved values.

## Diagnostic recording

Open the Diagnostics log viewer and use **Record** to change the amount of information collected.
INFO is the default for the console, application log and internal buffer.
DEBUG and TRACE temporarily increase detail for Audatty code for 15 minutes, even after closing the viewer.
Select INFO to stop early.
**Show from** only filters the displayed records.
Raw communication capture and the SSH library logging restrictions are independent of these controls.

Look for `SSH health` in the application log to follow a session across connection attempts.
The session identifier is generated locally and the attempt number increases on reconnect.
Audatty records the effective SSH keepalive in seconds, connection setup time, changed traffic totals every five minutes and an end summary.
The summary distinguishes local disconnect, system sleep, session closure, remote disconnect and failures when the cause is known.
Times of last activity are in UTC and durations are in milliseconds.
The counts cover shell output and completed shell writes except desktop sudo responses.
They exclude SSH protocol overhead, port forwarding and SFTP traffic.

### Application log rotation and retention

These JVM system properties are read at startup, before profile settings are loaded.

| Property | Default | Meaning |
|---|---:|---|
| `audatty.log.maxFileMiB` | 10 | Target maximum size of one application log file in MiB |
| `audatty.log.maxTotalMiB` | 100 | Combined budget for managed application logs in MiB |
| `audatty.log.maxAgeDays` | 30 | Maximum age since a file was last modified, in days |

For example, use `-Daudatty.log.maxAgeDays=14` to retain two weeks of application logs.
Use positive whole numbers and a total budget at least as large as one file.
If any value is invalid, Audatty uses all three defaults and reports `INVALID_LOG_LIMITS` in Diagnostics.

Files in the Audatty home directory under `logs` include a run timestamp, random run identifier and segment number.
The first record of a run opens a new file.
The next record starts a new file after 24 hours or before it would exceed the size target.
An oversized record stays intact.
When opening a file, Audatty removes expired managed files and then the oldest remaining closed files until the new segment fits.
Files still being written by another instance, oversized records and unavailable files can temporarily put the directory over budget.
Legacy timestamp-only logs, unrelated files, audit records stored separately and crash reports are outside this policy.
If file logging fails, check Diagnostics for `LOG_FILE_UNAVAILABLE` and verify disk space and permissions.
Audatty retries on the first event after a minute and reports the number of missed records when writing resumes.

## MCP

These settings control the optional local MCP endpoint.
The endpoint is disabled by default and exposes only the context and operations allowed by current saved-profile presets.
The streamable HTTP endpoint path is `/mcp`.
For the default bind address and port, native MCP clients connect to `http://127.0.0.1:37701/mcp`.
The HTTP `Host` must name `127.0.0.1` or `localhost` with the listener port.
Browser requests with an `Origin` header are unsupported, including browser-based inspectors without a native proxy.
Only POST requests to the exact `/mcp` path without a query string are accepted.
Clients can initialize with MCP 2025-06-18 or 2025-11-25.
Token and unauthenticated modes also support MCP 2026-07-28 per-request discovery.
Approval dialogs require a client that supports initialization.
If a client supports only per-request discovery, use token mode and configure the token header in the client.
Keep the default token header separate from the MCP version, method and name headers.
After a session expires or is revoked, initialize again without the old session ID.
Request bodies are limited to 64 KiB, with eight active handlers, sixteen queued exchanges, and a seventy-five-second response deadline.
Excess connections can be rejected by the HTTP executor; clients must use bounded retries.

### Enabled

- Appears in: Application.
- Code field: `McpSettings.enabled`.
- Inherited: No.
- Validation: Boolean.
- Current default: `false`.
- UI section: Application preferences / AI integration.
- Notes: When disabled, no MCP HTTP listener is started.

### Bind Address

- Appears in: Application.
- Code field: `McpSettings.bindAddress`.
- Inherited: No.
- Validation: Must be `127.0.0.1`.
- Current default: `127.0.0.1`.
- UI section: Application preferences / AI integration.
- Notes: Non-loopback binding is intentionally deferred.

### Port

- Appears in: Application.
- Code field: `McpSettings.port`.
- Inherited: No.
- Validation: Must be between 1 and 65535.
- Current default: `37701`.
- UI section: Application preferences / AI integration.

### Authorization Mode

- Appears in: Application.
- Code field: `McpSettings.authorizationMode`.
- Inherited: No.
- Values: `NONE`, `TOKEN`, `APPROVAL_DIALOG`.
- Current default: `APPROVAL_DIALOG`.
- UI section: Application preferences / AI integration.

`NONE` allows permitted read context but cannot authorize control grants, terminal input, lifecycle changes, or probes.
`TOKEN` authenticates one shared principal for this listener run; holders of the same configured credential are the same principal.
Use approval mode when clients require independent identities.
`APPROVAL_DIALOG` prompts only for an `initialize` request with an ID and no existing `Mcp-Session-Id` header.
The prompt blocks Audatty's other windows while it waits for an answer.
When Audatty is in the background, select **Review request** on the desktop alert to open the approval prompt.
On Windows, Audatty also flashes its taskbar button while the request needs attention.
Select **Allow all local MCP clients for this run** and click **Allow** to approve future local client connections automatically.
This choice lasts until the MCP listener stops or you choose **Tools > Reset AI Access**.
After approval, the initialize response returns a random `Mcp-Session-Id`; the client must retain and replay it on every subsequent request, including `notifications/initialized`.
The continuation credential stays in volatile memory, expires after fifteen minutes, and is invalidated by **Tools > Reset AI Access** or listener shutdown.
An expired, revoked or unknown well-formed continuation returns HTTP 404 before dispatch.
Discard it and initialize without a session header for fresh approval.
Malformed or duplicate credentials and unauthorized requests return HTTP 403.
If authorization expires after dispatch, verify the outcome before retrying any operation.
There can be at most sixty-four approved clients and one approval dialog in progress.
The legacy tool `clientId` argument remains accepted for compatibility but does not confer authority or choose the authenticated identity.
Control grants additionally expire after five minutes and bind to the authenticated principal, session, profile destination, and current preset.
Preset changes, profile replacement, session removal, grant release, expiry, and access resets invalidate the corresponding queued permits before execution.

### Permanent MCP token

- Appears in: Application.
- UI section: Tools / AI Access Status.
- Notes: Generate a token and copy it when displayed.
  The verifier in the profile directory lets the listener authenticate the same token after restart.
  Use Rotate Token to replace the current token or Revoke Token to remove it.
  Reset AI Access clears approvals and grants and keeps the permanent verifier.

### Temporary MCP token

- Appears in: Application.
- Inherited: No.
- Validation: Enter 1 to 1024 visible ASCII characters.
- UI section: Tools / AI Access Status.
- Notes: In `TOKEN` mode without a permanent token, enter a temporary token to start listening.
  Audatty keeps a verifier in memory until the listener stops.
  Use the same token in the configured HTTP header on the client.

### Access Token HTTP Header

- Appears in: Application.
- Code field: `McpSettings.accessTokenHttpHeader`.
- Inherited: No.
- Validation: Blank values become `X-Audatty-MCP-Token`.
- Current default: `X-Audatty-MCP-Token`.
- UI section: Application preferences / AI integration.
- Notes: Carries the access token for token authorization.

## Recent / Ad Hoc Connection Compatibility

These fields remain from earlier phases and are used to prefill the ad hoc
connection flow. They are not the saved-server model.

### Last Host

- Appears in: Application.
- Code field: `ApplicationSettings.lastHost`.
- Inherited: No.
- Validation: Null becomes empty string.
- Notes: Compatibility field.

### Last Port

- Appears in: Application.
- Code field: `ApplicationSettings.lastPort`.
- Inherited: No.
- Validation: Must be between 1 and 65535.
- Notes: Compatibility field.

### Last Username

- Appears in: Application.
- Code field: `ApplicationSettings.lastUsername`.
- Inherited: No.
- Validation: Null becomes empty string.
- Notes: Compatibility field.

### Last Private Key File

- Appears in: Application.
- Code field: `ApplicationSettings.lastPrivateKeyFile`.
- Inherited: No.
- Validation: Null becomes empty string.
- Notes: Compatibility field. Does not store passphrases.

## Group Structure

### Group ID

- Appears in: Group.
- Code field: `ConnectionGroup.id`.
- Inherited: No.
- Validation: Required, non-blank. Root group ID must be `root`.
- Notes: Internal identifier.

### Group Name

- Appears in: Group.
- Code field: `ConnectionGroup.name`.
- Inherited: No.
- Validation: Required, non-blank.
- Current default: root group defaults to `Connections`; new groups default to
  `New Group`.
- UI section: Group / Main.

### Child Groups

- Appears in: Group.
- Code field: `ConnectionGroup.groups`.
- Inherited: No.
- Validation: Null becomes empty list.
- Notes: Ordered list. Current UI supports add, duplicate, delete, and move
  within the same parent.

### Saved Servers

- Appears in: Group.
- Code field: `ConnectionGroup.servers`.
- Inherited: No.
- Validation: Null becomes empty list.
- Notes: Ordered list. Runtime active sessions are not persisted here.

### Group Source Type

- Appears in: Group.
- Code field: `ConnectionGroup.sourceType`.
- Inherited: No.
- Validation: Null becomes `INTERNAL`.
- Current default: `INTERNAL`.
- Notes: Virtual groups loaded from OpenSSH config use `SSH_CONFIG` and are not editable as Audatty-owned groups.

## Saved Server Identity

These settings define the remote endpoint or saved-server identity. They are
saved-server-only and should not be inherited.
For virtual saved servers from OpenSSH config, these fields are read-only in Audatty.

The **Effective settings** tab shows resolved values and their sources for a saved server.
The OpenSSH view shows the startup snapshot and lists directive limitations by name.
Audatty reports an unavailable source in the OpenSSH group and does not load cached hosts.
Duplicate IDs within one source are marked ambiguous in the explanation.
Private key paths and startup command contents are hidden in the explanation.

### Saved Server ID

- Appears in: Saved server.
- Code field: `SavedServerProfile.id`.
- Inherited: No.
- Validation: Generated UUID if blank.
- Notes: Internal identifier.

### Name

- Appears in: Saved server.
- Code field: `SavedServerProfile.name`.
- Inherited: No.
- Validation: Required, non-blank.
- Current default: `New Server` for manually added servers.
- UI section: Saved server / Connection.

### Host

- Appears in: Saved server.
- Code field: `SavedServerProfile.host`.
- Inherited: No.
- Validation: Required, non-blank.
- UI section: Saved server / Connection.
- Notes: Remote server address. This is intentionally connection-only.

### Port

- Appears in: Saved server.
- Code field: `SavedServerProfile.port`.
- Inherited: No.
- Validation: Must be between 1 and 65535.
- UI section: Saved server / Connection.

### Username

- Appears in: Saved server.
- Code field: `SavedServerProfile.username`.
- Inherited: No.
- Validation: Null becomes empty string.
- UI section: Saved server / Connection.
- Notes: Empty is allowed by the model but may not be useful for SSH.

### Startup Command

- Appears in: Saved server.
- Code field: `SavedServerProfile.startupCommand`.
- Inherited: No.
- Validation: Null becomes empty string.
- UI section: Saved server / Connection.
- Notes: Persisted but not yet fully wired into SSH shell startup behavior.
- Open question: Should startup command remain saved-server-only, become
  inheritable, or move into a separate launch section?

### Presentation Title

- Appears in: Saved server.
- Code field: `SavedServerProfile.presentationTitle`.
- Inherited: No.
- Validation: Null becomes empty string.
- Current default: empty.
- UI section: Saved connection / Connection.
- Notes:
    - When non-empty, shown prominently above the mirrored terminal in presentation mode.
    - The title is captured when an active session is opened.
    - Changing the saved-server value does not rename already-open active sessions.

### Legacy Shell Anti-Idle Settings

- Appears in: Saved server.
- Code field: `SavedServerProfile.antiIdleSettings`.
- Inherited: No.
- Validation: Null becomes disabled settings.
- Current default: disabled, interval `300`, empty sequence.
- Existing JSON values are preserved for compatibility.
- Use **Shell Timeout** for new configurations.
- Notes:
    - Shell anti-idle sends configured text to the remote shell.
    - Shell anti-idle is distinct from SSH keepalive.
    - Sequence contents are persisted in Audatty settings JSON.
    - Sequence contents should not contain passwords, tokens, or other secrets.

### Shell Timeout

- Appears in **Shell Timeout** for saved servers, groups, and OpenSSH profiles with local overlays.
- The whole policy inherits from the parent group unless the profile specifies its own policy.
- **From shell** reads Bash's reported `TMOUT`.
- If Bash reports an unknown (`-`) or disabled (`0`) timeout, Audatty cannot schedule an automatic hold from that report.
  The status bar explains the missing deadline when automatic holds are enabled.
  A compatible prompt can still accept **Hold Shell** manually.
- **Fixed estimate** uses the configured number of seconds from each reported primary prompt.
  This estimate does not change the server's timeout.
- **Warn before expiry** defaults to 120 seconds.
- The alarm and countdown appear in the session title and Connections row and refresh in five-second steps.
- The optional sound plays when a warning first appears in a background session.
- **Background warning sound** uses the same **None**, **Default**, and **Custom** chooser as session notifications.
- **Default** uses the existing profile-level `timeout-warning.wav` when present and otherwise plays the bundled warning.
- If the custom file cannot be played, Audatty logs the failure and tries the bundled sound.
- If the bundled sound cannot be played, Audatty logs the failure and uses the system beep.
- **Automatic hold** defaults to **Off**.
- **On Display Sleep** requests a hold when the desktop reports the display is off and the shell has a known deadline.
- **When Unattended** requests a hold in the final ten seconds before expiry, within the configured warning window, unless the foreground terminal has accepted keyboard input since the warning began.
- Changing focus or using the mouse leaves automatic protection armed.
- The countdown alarm is green while an automatic hold is pending, red after keyboard acknowledgement, and amber when neither state applies.
- In a tmux session with more than one warning, the alarm color follows the earliest pane deadline.
- AudaTTY makes one automatic attempt until the foreground terminal accepts keyboard input.
  A manual direct hold prevents a second automatic attempt at the same prompt and leaves the next prompt eligible unless an earlier automatic attempt is still in effect.
- **Session → Shell → Hold Shell** explicitly requests a hold at the primary Bash prompt.
- To upgrade a legacy pinned snippet, review **Set Up Shell Timeout**, replace the old snippet in Bash startup, and reconnect.
  The legacy snippet requires an exact match for both the hold duration and action.
  The current snippet receives those parameters from Audatty for each request.
  Hold duration controls how long Bash waits after a successful hold and is separate from the prompt deadline.
- When a hold starts, the Bash snippet prints the server's local date and time with its UTC offset.
- After using **Hold Shell** in the session toolbar, press Enter in the terminal to resume the default hold.
- A pause icon in Connections marks a confirmed hold, whether it started automatically or manually.
- Choose **Set Up Shell Timeout** in **Session → Shell → Target Server Snippets**, then copy the reviewed snippet to your interactive Bash setup after your existing prompt hooks.
- The snippet supports Bash 5.1 and later with prompt expansion enabled and uses Emacs Readline bindings for holds.
- The built-in hold waits for Enter for the configured duration, which defaults to 900 seconds.
- **Hold duration** accepts positive whole seconds up to the signed 64-bit range and shows the equivalent as `xD hh:mm:ss`.
- In a direct Bash session, the built-in hold restores the draft and cursor when the hold ends.
- Press Enter again if you want to run the restored draft.
- Custom hold functions and tmux holds require an empty primary prompt.
- To use a custom response, define and review a named Bash function that accepts the configured duration in seconds.
- The current snippet uses the configured duration and function from each request.
- Changing either setting applies to the next hold request.
- A legacy local override at `$AUDATTY_DIR/snippets/bash/timeout.sh` must be updated or moved aside to use the current built-in snippet.
- With tmux passthrough enabled, AudaTTY can show observed pane deadlines and displays the earliest by the alarm.
- To bulk-copy effective settings from a selected profile or group, use **Connections > Tags > Copy Shell Timeout to Tagged Profiles**.
- **Protect tmux while disconnected** defaults to off.
- Install **tmux Timeout Companion** from the same snippets menu, then use `audatty_tmux SESSION` from an SSH Bash session to attach to an existing tmux session.
- The companion requires Python 3 and tmux 3.4 or later, and the target panes need the Bash Shell Timeout snippet.
- Install the current tmux companion alongside the current Bash snippet when upgrading an older tmux setup.
- Enable `allow-passthrough` in tmux for prompt reporting.
- Each pane becomes eligible when AudaTTY observes its next prompt and the companion confirms the arm.
- The companion can make one guarded hold near expiry after detach, computer sleep, or transport loss.
- It checks the exact pane and rejects a detached hold while any tmux client is attached to that server.
- An acknowledged pane warning, a new managed attachment to the same tmux session, or a confirmed explicit disconnect cancels the corresponding pending hold.
- If cancellation is unconfirmed, check the remote pane before its deadline.

### Target Server Snippets

- Open **Session → Shell → Target Server Snippets** to choose Bash, Zsh, fish, or Generic and review the rendered command in Command Editor.
- Under `$AUDATTY_DIR/snippets`, Audatty first checks `bash/<id>.sh`, `zsh/<id>.zsh`, `fish/<id>.fish`, or `generic/<id>.sh` for the selected category, then uses the built-in version when the local file is absent.
- **Copy Built-in to Local** copies every bundled template and helper across all categories, with a choice to keep or replace existing files.
- **Install…** prepares a reviewed launch command or a local script file for the foreground account.
- The operator starts the selection and confirms the inspected changes at the terminal prompt.
- **Generic** includes separate Readline and tmux presets that run from any supported login shell and update a marked block in the account's configuration.
- Edit the local source and choose **Refresh** to see the change.
- The Command Editor keeps the reviewed snippet bound to the original SSH connection attempt.
- **Install SSH Public Key** accepts an OpenSSH `.pub` file and adds the key to the connected account's `authorized_keys`.
- **Apply Color Prompt Preset** sets a color prompt in interactive shells.
- To load snippets at startup, use the interactive setup in `~/.bashrc` for Bash, `~/.zshrc` for Zsh, or `~/.config/fish/config.fish` for fish.
- Keep editor and pager defaults, history settings, and aliases in the account's own setup.
- Load your prompt theme or the color preset before **Enable AudaTTY Shell Integration** so it can add terminal markers to that prompt.
- In Bash, load the optional Shell Timeout snippet after the other prompt hooks and leave `TMOUT` under the server's existing policy.
- **Enable sudo Askpass** sets up desktop approval for `sudo` and `sudo -A` in the current interactive shell.
- The desktop dialog shows the verified SSH destination alongside the server-reported user, host, and available command.
- Choose a session-sensitive sequence or enter a one-off value; Audatty remembers the last selected sequence for the reported user and host.
- The helper needs Python 3, an interactive TTY, and an executable directory in the remote account's home.
- When the desktop challenge is unavailable, the wrapper falls back to normal terminal sudo.
- Reinstall the snippet to replace an earlier installed version, and refresh any local template copies when needed.

### Snippet Variables

- Open **Snippet Variables** in Settings, a group or connection editor, or Manage Connection Tags.
- Each variable resolves from the saved connection, nearest ancestor group, ranked matching tags, the selected snippet's `.env` file, then application settings.
- An empty value overrides a lower-priority definition.
- The connection editor shows the winning saved scope for each configured key.
- Audatty reserves the `audatty_` prefix for built-in context, including the selected shell and verified connection information.
- See [Server Snippets](../components/app/server-snippets.md) for metadata, `.env` lookup, and expression syntax.

### SSH Keepalive Settings

- Appears in: Saved server.
- Code field: `SavedServerProfile.keepaliveSettings`.
- Inherited: No.
- Validation: Null disables the custom override.
- Current default: 240 minutes with a stored custom interval of `60` seconds.
- UI section: Saved server / SSH.
- Notes:
    - SSH keepalive uses SSH protocol heartbeat messages.
    - The SSH page and Effective settings show the four-hour default when the custom interval is off.
    - Enabling the override reveals the saved number of seconds.
    - Disabling the override keeps that number for later use.
    - Interactive shells send SSH IGNORE every 240 minutes by default, including ad hoc connections and existing profiles with the override off.
    - Audatty disables MINA's local inactivity cutoff for these transports, including dedicated bastion hops.
    - A heartbeat cannot prevent a shorter network timeout or restore a lost connection.
    - SSH keepalive is distinct from shell anti-idle and does not send shell input.

### SSH Keepalive Enabled

Select **Use custom SSH keepalive interval** to override the internal interval.
Clearing it retains the saved seconds for later use.

- Appears in: Saved server.
- Code field: `SshKeepaliveSettings.enabled`.
- Inherited: No.
- Validation: Boolean.
- Current default: `false`.
- UI section: Saved server / SSH.

### SSH Keepalive Interval Seconds

- Appears in: Saved server.
- Code field: `SshKeepaliveSettings.intervalSeconds`.
- Inherited: No.
- Validation: Non-positive values become `60`.
- Current default: `60` when the override is enabled.
- UI section: Saved server / SSH.

### Port Forwarding Rules

- Appears in: Saved server.
- Code field: `SavedServerProfile.portForwardingRules`.
- Inherited: No.
- Validation: Null becomes empty list.
- Current default: empty list.
- UI section: Saved server / SSH / Port forwarding.
- Notes:
    - Rules are persisted in Audatty settings JSON.
    - Choose **Add Rule…** or select a rule and choose **Edit Rule…** or **Remove Rule**.
    - Use **Save All** to save the profile or **Revert All** to discard pending changes.
    - Enabled rules start automatically when a session opens.
    - A listener stops when the session or named tunnel that opened it closes.
    - New rules start as enabled Local rules with listen address `127.0.0.1:8080` and destination `127.0.0.1:80`.
    - Dynamic SOCKS suggests listen port `1080` and hides the destination fields.

| Type | Where clients connect | Where SSH forwards the connection |
| --- | --- | --- |
| Local | To the listen address on your computer, for example `127.0.0.1:15432`. | The SSH server connects to a fixed destination it can reach, for example `db.internal:5432`. |
| Remote | To the listen address on the SSH server, for example `127.0.0.1:8080` from an app running there. | Audatty connects to a fixed destination your computer can reach, for example `127.0.0.1:3000` for a local dev server. |
| Dynamic SOCKS | To the proxy on your computer, for example `127.0.0.1:1080`. | The SSH server connects to the destination requested by the SOCKS client. |

### Port Forwarding Rule Enabled

- Appears in: Saved server.
- Code field: `PortForwardingRule.enabled`.
- Inherited: No.
- Validation: Boolean.
- Current default: `true` for new rules.
- UI section: Saved server / SSH / Port forwarding.

### Port Forwarding Rule Kind

- Appears in: Saved server.
- Code field: `PortForwardingRule.kind`.
- Inherited: No.
- Values: `LOCAL`, `REMOTE`, `DYNAMIC`.
- UI section: Saved server / SSH / Port forwarding.

### Port Forwarding Rule Bind Host

- Appears in: Saved server.
- Code field: `PortForwardingRule.bindHost`.
- Inherited: No.
- Validation: Blank values become `127.0.0.1`.
- UI section: Saved server / SSH / Port forwarding, labeled **Listen host**.
- Notes: `127.0.0.1` requests loopback on the listening side.
  For Remote forwarding, the SSH server's policy controls how the listener is exposed.

### Port Forwarding Rule Bind Port

- Appears in: Saved server.
- Code field: `PortForwardingRule.bindPort`.
- Inherited: No.
- Validation: Must be between 1 and 65535.
- UI section: Saved server / SSH / Port forwarding, labeled **Listen port**.

### Port Forwarding Rule Target

- Appears in: Saved server.
- Code fields: `PortForwardingRule.targetHost`, `PortForwardingRule.targetPort`.
- Inherited: No.
- Validation: Required for `LOCAL` and `REMOTE`; ignored for `DYNAMIC`.
- UI section: Saved server / SSH / Port forwarding, labeled **Destination host** and **Destination port**.

### Port Forwarding Rule Startup Failure Policy

- Appears in: Saved server.
- Code field: `PortForwardingRule.startupFailurePolicy`.
- Inherited: No.
- Current default: **Continue with warning**, including rules saved before this option was introduced.
- UI section: Saved server / SSH / Port forwarding / Add or edit rule, labeled **If rule cannot start**.

The policy applies when Audatty starts the forwarding listener as part of opening an SSH session.
After the listener is running, the client using the tunnel receives errors for its own forwarded connections.

| Policy | Result |
| --- | --- |
| Continue with warning | Opens the shell and shows a warning if the rule fails. |
| Continue silently | Opens the shell and records the rule failure in the application log. |
| Reuse existing tunnel | Uses a live Audatty-owned listener with matching endpoints and verified SSH path when available. If Audatty cannot start or find a match, it opens the shell and warns. |
| Abort SSH connection | Closes any listeners already started for this attempt and ends the SSH connection before opening the shell. |

Reused tunnels stay under the control of the session or named tunnel that opened them.

### MCP Access Preset

- Appears in: Saved server.
- Code fields:
    - `SavedServerProfile.mcpAccessPreset`.
    - `SavedServerProfile.mcpAccessEnabled` remains as a compatibility flag derived from the preset.
- Inherited: No.
- Validation: One of `OFF`, `READ_ONLY`, `CONTROL_AND_PROBES`, or `REVIEWED_CONTROL_AND_PROBES`.
- Current default: `OFF`.
- UI section: Saved server / AI Access.
- Notes:
    - `OFF` hides the saved server and its sessions from MCP.
    - `READ_ONLY` exposes redacted profile and session context.
    - `CONTROL_AND_PROBES` allows read context, terminal control grants, bounded terminal input, session lifecycle
      tools, and read-only no-PTY probes.
    - `REVIEWED_CONTROL_AND_PROBES` allows the operator to submit an MCP command staged for local review.
    - Its direct terminal input tools and dedicated development job channel are unavailable.
    - On `CONTROL_AND_PROBES`, direct command submission requires an observed idle prompt and one printable UTF-8 line of at most 4 KiB.
    - These presets exclude credentials, key paths, raw terminal contents, raw probe output and scrollback.

## Authentication

See [OpenSSH compatibility](openssh-compatibility.md) for the imported directive matrix and the difference between review and launch values.

### Authentication Method

- Appears in: Group, Saved server.
- Code fields:
    - Group: `ConnectionGroup.authenticationSettings.authentication`.
    - Saved server: `SavedServerProfile.authentication`.
- Inherited: Yes.
- Application default: Password authentication.
- Values: `PASSWORD`, `PUBLIC_KEY`, `KEYBOARD_INTERACTIVE`.
- UI sections: Group / Authentication, Saved server / Authentication.
- Notes: Empty group or saved-server value inherits from ancestor/application.
- Keyboard-interactive login asks for each SSH challenge on the reviewed destination and account.
- The answers apply only to that SSH login and are entered again for a new connection.

### Private Key File

- Appears in: Group, Saved server.
- Code fields:
    - Group: `ConnectionGroup.authenticationSettings.privateKeyFile`.
    - Saved server: `SavedServerProfile.privateKeyFile`.
- Inherited: Yes.
- Application default: Empty.
- Validation: Null becomes empty string.
- UI sections: Group / Authentication, Saved server / Authentication.
- Notes:
    - Used when effective authentication method is public key.
    - File selector is provided.
    - OpenSSH private-key files and PuTTY `.ppk` key files are supported.
    - The key path remains saved when another authentication method is selected.
    - Encrypted keys prompt for the passphrase locally, with up to three attempts per connection.
    - Passwords and private-key passphrases are intentionally not stored.
    - Password authentication prompts use transient sensitive-entry dialogs with
      a show toggle.

The SSH transport API supports an explicitly selected OpenSSH user certificate paired with its matching private key.
The desktop currently exposes file-key and keyboard-interactive authentication.
OS agent-backed identities, agent forwarding, security keys, smart cards, and GSSAPI require separate platform or fleet qualification.

### Host Certificate Trust (Transport API Only)

The default application policy rejects host certificates and retains the existing raw-key trust workflow.
Transport integrations can explicitly configure `HostCertificateAuthority` with one host and port, one exact principal, one CA public key, and revoked certificate serials.
Certificate validation includes signature, validity interval and explicit revocation; wildcard principals, conflicting raw-key pins and certificate first-use trust are rejected.
CA bindings never modify the known-hosts store and cannot substitute for raw-pin evidence required by reviewed routes or key enrollment.
The desktop has no CA configuration editor, OpenSSH CA/KRL import or authenticated rollover workflow in this checkpoint.
See [ADR 0025](../adr/0025-explicit-host-certificate-trust.md) for qualification and remaining P22a scope.

## Visual

The Visual tab saves inherited visual overrides to the selected internal group or saved profile.
For an OpenSSH profile it saves an Audatty overlay keyed by source and Host alias, leaving the OpenSSH file intact.
Blank fields inherit from the ancestor or application defaults.
Revert reloads the saved overrides without writing.
An unavailable or ambiguous target cannot save visual overrides.
Existing overlays are retained when their OpenSSH profiles are absent from the startup snapshot.

These settings affect terminal rendering and interaction behavior. They can be
defined at application level as defaults and inherited through groups and saved
servers.

### Terminal Padding

- UI section: Audatty / Settings / Appearance / Terminal Padding.
- Values: 0 to 32 logical pixels on each side, with 4 pixels by default.
- The gap is inside the terminal perimeter and applies to docked and detached sessions.

### Display Appearance

- On Windows, open **Display Appearance…** in application Settings or in an editable group, saved connection, or imported connection's **Appearance** section.
- The display containing the largest part of the terminal pane is the current display.
- The dialog describes that display and marks its saved row with a current-display icon.
- **Save current** stages a complete snapshot at the scope being edited, including inherited visual values.
- **Remove** stages removal of the selected row, including a row for a disconnected display.
- Save the parent editor to commit changes or cancel or revert it to discard them.
- A matching profile wins over ordinary Appearance at its own scope, then the usual scope order applies.
- An explicit 16 pt connection font still wins over a 22 pt application display profile unless the connection has its own display profile.
- For shared appearance that should follow later edits, save the display profile at the common ancestor.
- If display identity is unavailable, reconnect the display or use ordinary Appearance settings.

#### Remember position

- On Windows, enable **Remember position** for a display in application Settings → **Appearance** → **Display Appearance…**, then save Settings.
- The option is off by default and can be used without saving an appearance snapshot.
- Audatty remembers the main window's location after a move settles on an enabled display.
- At startup or after a monitor setup change, an exact workspace arrangement takes priority.
- Otherwise Audatty prefers the last-used monitor if it is connected and has an enabled, remembered position, then tries the monitor chosen by ordinary workspace placement.
- The remembered location is relative to that monitor's usable area, and workspace placement supplies the window size and maximized state.
- Moving the main window onto a monitor leaves it where you place it.

### Font Family

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.fontFamily`.
    - Group: `InheritableTerminalPreferences.fontFamily`.
    - Saved server: `SavedServerProfile.terminalPreferences.fontFamily`.
- Inherited: Yes for group and saved-server values.
- A blank inherited value inherits the ancestor font.
- A blank application value uses the bundled `DejaVu Sans Mono`.
- The application family and style also apply to snippet editors, capture previews and fixed-width diagnostics at each view's own size.
- Older settings that saved application-wide `Monospaced` without a face load as `DejaVu Sans Mono` and record the migration on the next save.
- UI sections: Application / Appearance, Group / Appearance, Saved server / Appearance.
- **Choose Font…** in application Settings lists the bundled and installed fixed-width families, styles and terminal sizes.
- An unavailable or proportional saved font stays in settings and fixed-width views use the bundled default until an available fixed-width family is chosen.
- An unavailable face uses the family's regular face.
- If the selected font lacks a glyph, the terminal uses Java `Monospaced` for that cell when it has the glyph.
- Plain-text views switch to Java `Monospaced` when it covers text the selected face cannot display.
- If the bundled font cannot load, Audatty uses Java `Monospaced` and reports recovery guidance in Appearance and the application log.
- Capture previews use the application font, while rich HTML reads with the recipient's monospace font and plain text carries only the captured text.
- Use the **Use inherited** button to remove a group or profile font override.

### Font Style

- Appears in: Application, Group, Saved server.
- Code fields: `TerminalPreferences.fontFace` and `InheritableTerminalPreferences.fontFace`.
- The chosen style is saved as the installed font's full face name.
- Overriding the family without a face uses that family's regular style.
- A size-only override inherits the family and style.
- Older settings that specify only a family and size use the regular face.

### Font Size

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.fontSize`.
    - Group: `InheritableTerminalPreferences.fontSize`.
    - Saved server: `SavedServerProfile.terminalPreferences.fontSize`.
- Inherited: Yes for group and saved-server values.
- Validation: Positive integer.
- Current application default: `14`.
- UI sections: Group / Visual, Saved server / Visual.

### Theme

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.theme`.
    - Group: `InheritableTerminalPreferences.theme`.
    - Saved server: `SavedServerProfile.terminalPreferences.theme`.
- Inherited: Yes for group and saved-server values.
- Values: `DARK`, `LIGHT`.
- Current application default: `DARK`.
- UI sections: Not currently user-editable.
- Notes: Dark mode is the product default; theme selection is intentionally hidden for now.

### Cursor Style

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.cursorStyle`.
    - Group: `InheritableTerminalPreferences.cursorStyle`.
    - Saved server: `SavedServerProfile.terminalPreferences.cursorStyle`.
- Inherited: Yes for group and saved-server values.
- Values: `BLOCK`, `UNDERLINE`, `BAR`.
- Current application default: `BLOCK`.
- The block cursor fills its cell when the terminal has focus and outlines the cell when focus moves elsewhere.
- UI sections: Settings / Appearance, Group / Appearance, Saved server / Appearance.

### Font Rendering Mode

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.fontRenderingMode`.
    - Group: `InheritableTerminalPreferences.fontRenderingMode`.
    - Saved server: `SavedServerProfile.terminalPreferences.fontRenderingMode`.
- Inherited: Yes for group and saved-server values.
- Values: `NORMAL`, `ANTIALIAS`, `CLEAR_TYPE`.
- Current application default: `ANTIALIAS`.
- UI sections: Application preferences, Group / Visual, Saved server / Visual.
- Notes:
    - Controls Java2D text antialiasing hints for terminal glyph rendering.
    - `CLEAR_TYPE` maps to LCD subpixel text antialiasing.
    - Visual preview uses the selected or inherited font rendering mode.

### Scrollback Size

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.scrollbackSize`.
    - Legacy mirror: `ApplicationSettings.scrollbackSize`.
    - Group: `InheritableTerminalPreferences.scrollbackSize`.
    - Saved server: `SavedServerProfile.terminalPreferences.scrollbackSize`.
- Inherited: Yes for group and saved-server values.
- Validation: A whole number of at least `1000`.
- Current application default: `10000`.
- UI section: **Terminal** in application, group, and saved connection settings.
- Notes: `ApplicationSettings.scrollbackSize` is retained for compatibility and
  mirrors `terminalPreferences.scrollbackSize`.
  A new session uses the resolved value as its history limit.
  Existing settings below `1000`, including zero, load as `1000`.
  Enter `200000` to retain up to 200,000 rows per new session.
  **Capture Terminal → Export…** saves the entire retained history and live screen in the **Scrollback and screen** capture.
  The on-screen preview is limited to 65,536 characters independently of the export.

### Paste Policy

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.pastePolicy`.
    - Group: `InheritableTerminalPreferences.pastePolicy`.
    - Saved server: `SavedServerProfile.terminalPreferences.pastePolicy`.
- Inherited: Yes for group and saved-server values.
- Values: confirm multiline, paste immediately, reject multiline.
- Current application default: confirm multiline.
- UI sections: Settings / Terminal, Group / Terminal, Saved server / Terminal.

### Terminal Parser Plug-In

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.parserPluginId`.
    - Group: `InheritableTerminalPreferences.parserPluginId`.
    - Saved server: `SavedServerProfile.terminalPreferences.parserPluginId`.
- Inherited: Yes for group and saved-server values.
- Current application default: `vt-xterm`.
- Notes:
    - Selects the terminal protocol parser plug-in for sessions opened from the
      effective profile.
    - Unknown values fall back to the default VT/xterm-compatible parser.
    - This option is intentionally not exposed in the first UI slice; it exists
      so future exotic terminal support can be selected without changing the
      renderer or SSH transport.

### Border Color

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.borderColor`.
    - Group: `InheritableTerminalPreferences.borderColor`.
    - Saved server: `SavedServerProfile.terminalPreferences.borderColor`.
- Inherited: Yes for group and saved-server values.
- Validation: Empty means inherit/no value. Non-empty values must use `#RRGGBB`.
- UI sections: Group / Visual, Saved server / Visual.
- Notes: Intended to visually distinguish sessions, for example production
  systems.

### Border Size

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.borderSize`.
    - Group: `InheritableTerminalPreferences.borderSize`.
    - Saved server: `SavedServerProfile.terminalPreferences.borderSize`.
- Inherited: Yes for group and saved-server values.
- Validation: Non-negative integer.
- UI sections: Group / Visual, Saved server / Visual.
- Notes:
    - Interpreted as pixels.
    - Applied only when effective border color is defined.
    - Border is rendered outside the TTY cell grid and is accounted for in
      terminal row/column size calculation.

### Tint Color

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.tintColor`.
    - Group: `InheritableTerminalPreferences.tintColor`.
    - Saved server: `SavedServerProfile.terminalPreferences.tintColor`.
- Inherited: Yes for group and saved-server values.
- Validation: Empty means inherit/no value. Non-empty values must use `#RRGGBB`.
- UI sections: Group / Visual, Saved server / Visual.
- Notes: Tints the whole terminal panel without replacing terminal colors.

### Tint Strength

- Appears in: Application, Group, Saved server.
- Code fields:
    - Application: `TerminalPreferences.tintStrength`.
    - Group: `InheritableTerminalPreferences.tintStrength`.
    - Saved server: `SavedServerProfile.terminalPreferences.tintStrength`.
- Inherited: Yes for group and saved-server values.
- Validation: Integer 0-100.
- UI sections: Group / Visual, Saved server / Visual.
- Notes:
    - `0` means no tint effect.
    - `100` means strongest supported mix, not complete color replacement.
    - Visual preview shows font, theme, border, tint, sample terminal text, and a
      color grid.

## Active Session Runtime State

Set a saved profile's local environment from `Connections > Set Profile Environment`.
Profile icons in Connections are red for production, amber for test, and teal for development.
Group icons and profiles with no assigned environment are neutral gray.
Classified sessions show an environment badge in the terminal header, and production sessions also have a red perimeter.
The perimeter reserves the same space in every environment, including in Presentation Mode.
The Visual tab's border and tint apply inside the perimeter, and the tint composites over terminal content.
Committed visual changes apply to terminals already open for that profile, including inherited changes from its groups.
Running sessions keep their opening parser, scrollback capacity, and configured paste policy.
The application stores the classification under the profile directory using the source and profile identifiers.
Production sessions review paste findings even when the profile normally allows the paste.
An existing rule that rejects multiline paste still applies.

Active sessions are runtime-only children of saved servers in the connection
manager tree. They are not persisted.

### Session ID

- Appears in: Active session.
- Code fields: `ActiveSessionNode.id`, `ManagedSession.id`.
- Persisted: No.
- Notes: Runtime identifier.

### Session Title

- Appears in: Active session.
- Code fields: `ActiveSessionNode.title`, `ManagedSession.title`.
- Persisted: No.
- Notes: Usually based on saved-server name.

### Terminal Panel

- Appears in: Active session.
- Code field: `TerminalPanel`.
- Persisted: No.
- Notes: Holds runtime terminal parser/model/rendering state.

### Presentation Title

- Appears in: Active session.
- Code field: `ActiveSessionNode.presentationTitle`.
- Persisted: No.
- Notes: Runtime copy of the saved-server presentation title used by the shared presentation window.

### Session Coordinator

- Appears in: Active session.
- Code field: `TerminalSessionCoordinator`.
- Persisted: No.
- Notes: Owns SSH lifecycle for the active session.

### Session Status

- Appears in: Active session.
- Code field: `TerminalSessionStatus`.
- Persisted: No.
- Notes: Displayed in tree/status area and drives session-state icons.

## Current Gaps And Review Questions

- Application, group, saved-server, and virtual-server panels now assemble tabs through the modular contribution
  contract.
- Saved-server duplicate-name handling is basic; copied nodes receive ` Copy`
  suffixes but uniqueness is not enforced comprehensively.
- Group move currently means ordering within the same parent. Cross-parent move
  is not yet modeled in the UI.
- Startup command is persisted but needs review before deciding whether it
  should be inherited, saved-server-only, or moved to a separate launch section.
- Authentication inheritance currently covers method and private key file only.
- Passwords and private-key passphrases remain intentionally unstored.
- Active sessions are not restored after restart.

### Experimental dedicated development session

Set the JVM system property `audatty.devjob.fixtureProfileId` to the saved profile ID of the disposable SSH fixture.
The profile requires `CONTROL_AND_PROBES`, a current control grant, a verified direct connection and the Development environment.
Run the disposable fixture with protocol v2.
The ready handshake has a five-second limit, and the fixed recipe has a 60-second limit.
Only one dedicated job session can run at a time.
