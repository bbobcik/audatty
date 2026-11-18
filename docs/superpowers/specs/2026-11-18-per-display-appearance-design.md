# Per-display terminal appearance

## Intent

A user can keep a larger terminal font on a large external monitor and a smaller font on a notebook panel, even when both displays are connected.
Save appearance against the individual display so it follows that display across desktop arrangements.
The main workspace, detached terminals, and full-screen terminals can each have a different effective appearance.

Window placement remains governed by the workspace and monitor-setup rules in [ADR 0026](../../../doc/adr/0026-session-workspace-and-windowing.md).
The first release supports per-display terminal Appearance on Windows at the existing application, group, saved connection, and imported connection scopes.
Other platforms continue to use ordinary Appearance settings and preserve any saved display profiles when writing settings.
Presentation Mode and auxiliary windows keep their own appearance rules.
Source-owned configuration stays read-only and imported-connection entries use Audatty's local overlay.

## Approaches

- **Scope first, selected.** Prefer the matching display snapshot to the regular Appearance at that same scope, then apply the normal inheritance order.
  A connection's explicit regular 16 pt still wins over a 22 pt application profile for the external display.
  If the connection inherits its font size, it receives the display-specific value from the winning ancestor.
- **Display first.** Give a matching display entry priority over regular appearance at every scope.
  The application display profile would replace the connection's explicit 16 pt unless the connection had a matching display entry of its own.
  Shared display settings would be easy to impose, at the cost of changing the meaning of existing connection overrides.

## Saved snapshots and inheritance

At each eligible scope, a display profile is a complete snapshot of the effective visual values supported at that scope, including fields inherited there at the time of the save.
For an application or group snapshot, resolve only through that scope so a selected connection's overrides cannot leak into its ancestor.
Use the existing rules for coupled values such as font family and face.
Store explicit no-color or default states as values where the current model supports them so they remain distinct from unsaved entries.

For each window, resolve application defaults, group ancestry, and the connection or local overlay in their existing order, including any existing restrictions on editable or locked values. [Configuration ADR](../../../doc/adr/0023-improve-configuration.md)
At a scope with a matching display snapshot, use its captured visual values for that scope.
At scopes without a match, use their ordinary explicit values and inherit blanks as usual.
Keep ordinary settings as the fallback for an unknown display, a missing match, or a removed entry.

Later ancestor edits update descendants that still inherit those fields.
A descendant snapshot keeps the values it captured until it is removed or replaced.
Put a shared display profile on the common ancestor when its descendants should continue to inherit future edits.

## Current display

Measure the visible terminal pane in Swing's logical desktop coordinates and select the display with the greatest intersection area in that coordinate space.
This also covers a pane spanning three displays without a single display covering half.
On an exact tie, retain the previous display if it is still tied, otherwise choose a deterministic display.
For a dialog opened from a live terminal, use that terminal pane.
When there is no live terminal, use the main workspace area reserved for the terminal.
The position of the dialog itself has no bearing on the choice.

Recognize the same physical display after rearranging the desktop, changing the primary display or scaling, or reconnecting the display when its identity can be verified.
Use Windows-supplied display identity where available.
Treat the name, resolution, scaling, and physical dimensions as descriptions.
If identification is ambiguous or unavailable, keep the saved entries, apply the ordinary appearance, and explain the issue in the display information.
Validate the matching strategy against docking and two identical-model monitors before claiming support for automatic matching.

On launch, moving a window between monitors, a settled display change, docking or detaching a terminal, and entry to or exit from terminal full screen, resolve against the pane in its current host.
Coalesce transitional geometry so that crossing a display boundary applies the result after the reference pane settles.
Apply through the existing terminal appearance and viewport resize path.
The same session, transport, and terminal buffers remain in use.

## Display Appearance dialog

On Windows, add **Display Appearance…** wherever the terminal **Appearance** section is available.
The dialog lists one row per saved display profile at that scope, including disconnected displays, with an appearance summary.
A prominent icon marks the row for the current display, independent of selection, with the accessible description **Current display**.
When the current display has no local row, the information area still identifies the display and indicates the source of the appearance through the normal fallbacks.

Show a read-only summary of the display containing the largest part of the reference pane.
Include the display name, resolution and scale when reported, and physical size when available.
Refresh the summary and current-row marker when the reference pane changes displays.

**Save current** captures effective Appearance at the editor's scope for the current display and adds or replaces its row.
To set up a monitor without changing the regular Appearance, let the operator adjust the candidate values using the existing Appearance controls in the dialog.
Seed those controls from the effective Appearance at the edited scope and store the resulting complete snapshot.
Keep a pending edit attached to the display it was created for and prevent a move during editing from saving it to a different display.
Preserve the usual editor Apply, Cancel, validation, and stale-edit behavior when staging a snapshot or removal.

**Remove** removes the selected saved row at this scope, whether its display is connected or disconnected.
If it was active, resolving the appearance again immediately reveals the fallback once the edit is committed.
Keep the regular Appearance fields and profiles at other scopes independent of these operations.

## Implementation boundaries and acceptance

Keep display detection and window observation in the app desktop layer and pass a display identity to the settings resolver.
Keep persisted appearance snapshots and resolution independent of AWT and transport objects.
Reuse existing config storage and draft workflows, and read existing settings without a migration requirement when no display profiles are present.
The provider APIs, persistence representation, and editor layout are implementation choices within these rules.

Verify the scope-first example, normal inheritance at multiple group levels, snapshot retention after ancestor edits, fallback after removal, and reload of pre-feature settings.
Verify that a saved profile follows its display across topology changes and that uncertain identity leaves the ordinary appearance in effect.
Verify save and remove from all eligible editors, cancellation, the current-row marker, display information, and independent display selection for docked, detached, and full-screen terminals.
Use headless tests or isolated displays for automated checks.
Perform physical mixed-DPI docking and window-move checks on Windows before declaring monitor switching verified.
