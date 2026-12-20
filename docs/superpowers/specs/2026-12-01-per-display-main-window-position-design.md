# Per-display main-window position

## Intent

Let Windows users opt in to remembering the Audatty main window's position on individual physical monitors.
A remembered position can follow a monitor across desktop arrangements while exact workspace arrangements keep priority.
The feature applies to the main window at application scope.

## Approaches

- **Automatic capture with fallback restore, selected.** Remember the most recent settled user placement on an opted-in monitor and restore it at startup or after a monitor setup change when there is no exact arrangement.
- **Explicit save.** Capture the position when the user saves Display Appearance, which keeps the chosen position fixed until the next deliberate save.
- **Restore on monitor entry.** Apply the stored position whenever a user moves the main window onto that monitor, which makes the window snap after a drag.
- **Keep the existing monitor choice.** Apply a remembered position only after ordinary recovery has picked a monitor.
  The selected alternative gives the last-used monitor priority when it is connected and has an enabled, usable position.

## Remember position

Add **Remember position** to application-level **Display Appearance…** as a per-monitor option, off by default.
Stage the option in the existing settings editor and apply it when the parent editor is saved.
Allow the option to be used independently of a terminal appearance snapshot.
Identify the display by the existing Windows display identity and use the main window's greatest overlap with the displays to measure its placement.
Learn the X and Y offsets from the monitor's usable work area when the main window settles in its normal state.
Once enabled, automatically update that monitor's saved position after settled user moves, including moves between monitors.
When enabling the option for the monitor that currently holds the main window, learn its current normal position once the settings are saved and the geometry is stable.
Skip capture during topology changes and automatic workspace placement so transient bounds and programmatic moves cannot overwrite a remembered position.
Keep learned coordinates and the last-used fallback reference in local window-placement state so automatic updates cannot overwrite an open settings draft.
Disabling the option makes that monitor's position ineligible for automatic capture and restore.

## Restore order

1. Use the existing exact arrangement for the destination monitor setup, including cached or saved arrangements according to the current workspace rules.
2. With no exact arrangement, prefer the monitor where the main window last settled if it is connected, identifiable, and has **Remember position** enabled with a usable saved position.
3. If that monitor is ineligible, use the existing placement rules to choose a monitor and apply the chosen monitor's remembered position when eligible.
4. If there is no eligible remembered position, use the current placement behavior.

Apply the remembered location to the main window's normal bounds while retaining the size and maximized state supplied by workspace placement.
Clamp the resulting bounds to the current work area using the existing window-placement rules.
Use the existing off-EDT monitor inventory, and require it to match the settled monitor setup before using a remembered position.
Resolve the startup placement before the frame first appears, using ordinary placement if display identity is unavailable within the startup decision.
Use the same fallback when identity is missing or ambiguous during a monitor setup change, while retaining the stored positions for later use.
During ordinary dragging, remember the final position and leave the window where the user placed it.

## Acceptance

Verify that enabling, saving, canceling, and disabling the option follow the existing settings workflow, including on installations with existing profiles.
Verify that settled moves persist independently per opted-in monitor and that OS or app placement during a topology change cannot overwrite those positions.
Verify that an exact arrangement wins, that a connected last-used monitor can be selected after rearranging the desktop, and that recovery uses the ordinary target when the preferred monitor is absent or ambiguous.
Verify that moving onto another monitor never snaps the window, that usable bounds are clamped, and that size and maximized state come from existing workspace placement.
Use headless tests for placement and persistence, with a focused isolated or single Windows desktop acceptance run for display-change wiring.
