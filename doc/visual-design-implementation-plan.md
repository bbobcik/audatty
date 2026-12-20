# Audatty visual design implementation plan

**Status** — Phases 0–5 implemented and checked on Windows, with remaining checks and per-window exceptions recorded in the [review inventory](visual-review-inventory.md).
The original comparison uses 0.8.2 at `d05543d4`.

**Goal** — Before typing, an operator can identify the destination and tell whether the shell will accept input.
When editing a profile, the operator can read every choice, distinguish effective values from overrides and predict what a button will do.
Preserve the compact keyboard-first workspace and the terminal’s available rows and columns.

## Scope and evidence

The audit used the released Swing components, synthetic profiles and an isolated Windows desktop.
The finding numbers below correspond to the illustrated audit and make this plan usable independently of the local report.
The 150% examples used FlatLaf scaling, which does not establish behavior during physical monitor changes.
The installed release and the pending workspace, display and scrollback edits are different baselines.

| Finding | Evidence or problem | Delivery |
|---|---|---|
| 01 · Destination identity | At 920 × 560 and 150%, Primary and Standby lost the distinguishing suffix in both the tree and header | 2A |
| 02 · Policy choices | Paste options clipped at standard size and authorization choices truncated at 150% | 2B |
| 03 · Failure recovery | Dismissing a transport failure left “Connection failed · Keys to shell” beside the old prompt | 2A |
| 04 · Terminal capacity | With the fixture font, 980 × 640 provided 73 columns and 920 × 560 provided 66 | 4A |
| 05 · Connection finder | Combined strings obscure host differences and node 10 sorts before node 5 | 4B |
| 06 · Effective configuration | The SSH editor shows a 240-minute default beside a disabled 60-second field and Effective settings omits the duration | 3A |
| 07 · Diagnostics | The first view after failure showed startup records and two selectors lacked accessible names | 4C |
| 08 · Action placement | Primary and cancel order varies between comparable dialogs | 3B |
| 09 · Palette and icons | Active tree green measured 2.24:1 against the sampled gray selection | 1A, 2A, 5 |
| 10 · Form structure | Inconsistent page insets, empty conditional rows and ambiguous color fields | 1B, 2B, 3A |
| 11 · Dialog structure | Task, editor, picker and inspector windows need consistent sizing, focus and footer behavior | 1B, 3B, 4B–4C |

## Delivery order

Start with a small shared foundation and prove it on the three major findings before broad migration.
Each numbered letter is an independently reviewable change with focused tests and a before/after example.
Keep structural refactoring separate from behavioral changes where it helps review.

### 0 · Establish the comparison baseline

- Inspect the current diff before touching shared files, especially `MainWindowFactory`, `PreferencesDialog`, `MainWindowConfigurationPanelFactory`, `TerminalPanel` and `GuiWorkspaceFixture`.
  Preserve unrelated changes and reproduce each issue on the implementation baseline before modifying it.
- Reuse the isolated Swing fixture with two look-alike environments, two sessions on the same host, long usernames, a nonstandard port, 16 saved profiles, an empty inventory and a simulated failure.
  Keep the full set of identifiers synthetic and use a temporary home with no live SSH access.
- Inventory the remaining windows by workflow, owner, shared actions, preferred size, focus order, risk and current test.
  Record each as migrated, already conforming, or deferred with a reason.
  The original audit sampled common workflows and did not verify every dialog.

### 1A · Centralize color and icon meaning

Extend `GuiDefaults` with a palette in `app.gui` that maps a semantic role and visual state to a foreground and surface.
Keep icon geometry local to each icon family.
Use these proposed light-theme colors as starting values and validate the combinations against rendered backgrounds.

| Role | Candidate | Use |
|---|---|---|
| Body / secondary | `#202833` / `#48576B` | Text, hints, units and inactive state |
| Action / information | `#285C93` | Separate roles for available actions and neutral messages |
| Connected | `#17633D` | Ready and success, with a check or dot |
| Attention | `#735310` | Pending and warning, with a clock or warning shape |
| Failure / destructive | `#9F362F` | Separate roles for failed state and destructive actions |
| Held | `#604694` | Held or paused, with a distinct shape and duration |
| Toolbar / decorative divider | `#EAF0F6` / `#D2DDE9` | Existing light surfaces and nonessential separators |

- Use FlatLaf defaults for focus, disabled controls and selection, including the paired foreground on focused selection.
  Check inactive selection separately.
  Keep ordinary Close neutral, Disconnect distinct from Delete profile, and Reconnect in the action family.
- Preserve the 16-unit toolbar canvas, optical alignment and consistent stroke weight.
  Keep click targets larger than glyphs and include a tooltip, accessible name and keyboard route for every icon-only action.
- Migrate `WorkspaceIcon`, `SessionTreePresentation`, `NodeIcon` and the status bar together.
  Follow with diagnostic levels, notices, validation and shared SFTP controls.
  Keep terminal ANSI colors, user tints, file categories and communication direction separate from state colors.
- Test contrast numerically and review an icon sheet on actual surfaces.
  Target at least 4.5:1 for normal text and 3:1 for essential graphics.
  Check that state remains readable in grayscale and when selected.

### 1B · Establish shared form and dialog layouts

Build on `GuiLayouts`, MigLayout, `ResizableOptionPane` and the Corusco bindings in [ADR 0022](adr/0022-corusco-swing-presentation-models.md).
Keep these helpers in the presentation layer and adopt them one screen at a time.

- Standard forms start with 18 horizontal and 16 vertical logical units of padding, 12 between label and field, 8 before a related action, 8 between rows and 16 between groups.
  Provide a compact variant for short dialogs and a trailing action column for inherited settings.
- Use one page title, bold section headings, regular field labels and secondary guidance.
  Align multiline labels with the first control, keep numbers compact, let paths grow and place units beside values.
- Bind labels to the actual focusable controls.
  Give checkboxes clickable text and expose the purpose of each chooser.
  Hide the entire conditional row together and move focus safely when the active control disappears.
- Size from content within the available work area.
  Let the body scroll and keep the footer reachable during resizing.
  Preserve existing placement keys and draft ownership.
  Avoid fixed dialog dimensions as the only layout mechanism.

### 2A · Protect session identity and recovery

- In `SessionTerminalView` and the connection tree, reserve room for the session ordinal, distinguishing profile text and endpoint.
  Shorten shared text in the middle and move infrequent actions into an accessible overflow menu before losing the distinguishing portion.
  Keep the full identity available by keyboard and tooltip.
  For unresolved ambiguity, show a second identity line or explicit disambiguation.
- Derive the header and status from the committed session, actual connection state and keyboard ownership together.
  Retain a visible Failed or Disconnected label even with the status bar hidden.
  Keep scrollback readable, suppress the shell-routing cue while unavailable and surface the existing safe recovery text.
  Reuse the enabled-state checks on Reconnect and offer the existing manual path when required.
- Preserve [ADR 0026](adr/0026-session-workspace-and-windowing.md) for focus, identity, detached views and Compact Mode.
  Dismissing a notice, changing tree selection or resizing must never redirect input or replay a command.

**Gate** — Distinguish both look-alike sessions before typing at 920 × 560 and 150%.
After failure, dismiss the notice, switch sessions and return.
The correct actionable state must remain visible until the connection changes.

### 2B · Repair clipped choices and incomplete rows

- Pilot the shared layouts in Settings → Terminal and AI Access, then profile Authentication.
  Stack or wrap paste and authorization choices, keep descriptions readable and remove orphaned token-header and private-key labels.
- Keep authorization, paste protection, validation and default values unchanged.
  Reuse the model bindings for enabled and selected states.

**Gate** — Read every option, its checked state and any validation message at standard and enlarged sizes without widening the window.
Verify keyboard traversal, conditional visibility, save, cancel and reopening with the same values.

### 3A · Align profile and application settings

- Use the same page rhythm for Appearance, Terminal, SSH, Shell Timeout, Notifications, Presentation, Input Sequences and Snippet Variables.
  Align empty states and action rows with the title.
  Reuse the existing appearance preview and pair each swatch with a readable value or default indicator.
- Show the resolved value, source and override action together.
  Use the existing keepalive policy and explanation path as the source of the effective interval.
  Display “Every 4 hours (default)” consistently, then verify a 60-second override and reset.
  Keep the saved custom value intact.
- Explain Bash hold policy separately from SSH transport keepalive.
  Distinguish configured policy from a deadline actually observed on a live shell.
  Keep Save and Revert at the containing editor level.

### 3B · Normalize dialog behavior

| Variant | Pilot | Proposed behavior |
|---|---|---|
| Task | Connect | Focus the first required field, show inline errors, then Connect and Cancel |
| Editor | Settings | Stable navigation and footer, Save and Cancel, existing dirty-draft checks |
| Picker | Session Overview | Focus search or selection, confirm only a unique target, then Cancel |
| Inspector | Session Inspector | Identity and state first, technical detail on demand, secondary actions separated from Close |

Right-align the primary action followed by Cancel for ordinary confirmation dialogs.
Preserve explicit approval and safe defaults for sudo, credentials, host trust, destructive prompts and MCP.
Check Enter, Escape, Tab, Shift+Tab, validation focus and focus restoration for each pilot.
Apply the pattern to remaining inventoried dialogs in small workflow groups after the pilots pass.

### 4A–4C · Improve recurring operator workflows

- **4A — Terminal capacity.** Offer a one-action 80-column fit using current cell metrics, insets and available width.
  Respect manual splitter positions and existing Compact Mode.
  At 980 × 640 with the fixture font, reach 80 columns without shrinking the font.
  If the display cannot fit 80 columns, keep the user’s font and show the available result.
- **4B — Saved connections.** Align name and destination, show source and group as secondary information and sort numeric suffixes naturally with deterministic ties.
  Distinguish View details, Reveal in tree and Open Session.
  Preserve filtering, tags, ambiguity checks and stable selection across sorting.
  Verify node 5 precedes node 10 and similar hosts are distinguishable without horizontal scrolling.
- **4C — Diagnostics.** Open at the latest record, preserve manual position on refresh and provide Jump to latest.
  Separate recording level from display filters and name both selectors accessibly.
  Add text filtering over redacted snapshots and a session filter using explicit safe metadata where available.
  Keep unscoped events discoverable and distinguish the health correlation ID from the runtime session ID.
  Verify the most recent failure is visible on first open and filtering never changes recording.
  Preserve [ADR 0016](adr/0016-internal-logging-buffer.md) and its redaction boundary.

## 5 · Verification and completion

| Check | Acceptance evidence |
|---|---|
| Layout | Compare 920 × 560, 980 × 640, 1100 × 720, 1366 × 768 and 1440 × 900 at default scale, plus narrow and typical sizes at 125%, 150% and 200% |
| Interaction | Keyboard-only walkthroughs, accessible names, visible focus, disabled states, high contrast, long labels, empty and populated data |
| Session safety | Connected, connecting, failed, held, disconnected and recovering sessions in docked, detached and compact views |
| Forms | Inherited, overridden, invalid and dirty values survive expected navigation, save, cancel and reopen behavior |
| Consistency | Review palette use and layout exceptions, compare the icon sheet and matched before/after views, and update the window inventory |

Use focused JUnit Jupiter and AssertJ checks for each change, including the existing workspace, preferences, shell-timeout, connection inventory and diagnostics suites.
Run Swing acceptance on an isolated display with synthetic data.
Run the normal build and packaged launcher smoke test for integrated look-and-feel and workspace changes.
Record any unverified physical DPI transition or screen-reader behavior separately.
Update configuration and shortcut documentation with visible behavior changes.

The work is complete when the three major findings pass their gates, every remaining finding has verification evidence or an explicit deferral, and the original audit scenarios have been rerun.
Graphics-driver resilience, native crash recovery, release packaging for distribution and installation remain separate work.
