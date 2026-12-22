# ADR 0009: Presentation Mode

## Status

Accepted

## Date

2026-05-28

## Context

The wishlist includes a presentation mode with a separate inert window that clones the current terminal panel.
The presenter window should be useful when sharing a terminal session with an audience.
It should not accept input and should not change SSH session size.

The current terminal renderer is a Swing component tied to one `TerminalScreen`.
Swing components cannot be displayed in two parent containers at once.
A precise styled clone therefore needs either a reusable renderer extraction or a dedicated mirror component.

## Decision

Implement presentation mode in subphases.
The first subphase provides an inert text mirror of the selected active terminal.
The mirror uses the selected terminal's visible text, font family, theme colors, and a larger font size.
The grid is centred in the window on a matte shaded from the terminal theme.
After the presenter resizes the window, or the source grid changes, the window shrinks around the grid.
The shrinking never exceeds the size the presenter chose and leaves maximized and tiled windows alone.
The source terminal is never resized.
It refreshes periodically and does not send input to the session.

Exact styled cell rendering, transient screenshots, and graphic annotation are deferred.
The presentation window can show a transient special-key overlay when enabled in application presentation settings.
The overlay is painted over the terminal mirror and does not participate in layout sizing.
Repeated special keys within the overlay timeout are appended to the visible overlay text.
While presentation mode is active, icon-only controls in the presenting session's toolbar set the runtime keystroke overlay mode.
The controls follow the session when it moves between the workspace and a detached window.
The supported modes are no keystrokes, special keystrokes only, and special keystrokes plus following printable keys typed within the overlay timeout.
The main window's `View > Presentation Keystrokes` menu also works when the session toolbar is hidden.

## Feature List

- Add a `View > Presentation Mode` action.
- Enable the action only when an active session is selected.
- Open a separate presentation window for the selected active session.
- Show an inert mirror of the selected terminal's visible text.
- Use the selected terminal's font family and theme colors.
- Use a larger presentation font.
- Refresh the mirror while the presentation window is open.
- Do not route keyboard input from the presentation window to SSH.
- Do not resize the source terminal or change its negotiated row and column count.
- Document the initial presentation mode behavior.
- Show the keystroke controls in the presenting session's toolbar while presentation mode is active.
- Let the operator choose the current session keystroke overlay mode from icon-only radio controls.

## Out Of Scope

- Exact styled cell rendering.
- Cursor rendering.
- Text selection in the presentation window.
- Transient screenshots.
- Graphic annotation.
- Multiple synchronized presentation windows for one session.
- Presentation-specific persisted settings.

## Subphases

### Phase 6A: Inert Text Mirror

**Completed.** Commit `fa75154` added the separate presentation mirror.

Add the menu action and separate inert text mirror window.
This phase should land as one commit.

### Phase 6B: Styled Terminal Mirror

**Completed.** `TerminalMirrorPanel` uses the shared terminal painter, with coverage in `TerminalMirrorPanelTest`.

Extract or share terminal cell rendering so the presentation window can render colors, text styles, cursor state,
borders, and tint.
This phase should have its own ADR update or follow-up ADR if renderer extraction changes terminal Swing architecture
materially.

### Phase 6C: Presentation Tools

Add transient screenshots and graphic annotation after the styled mirror exists.
Each tool can be its own commit if the implementation is separable.

## Implementation Notes

The first mirror should be app-owned Swing UI.
It should depend on `TerminalPanel` as a read-only source.
It should call `visibleText` and `preferences` only.
It must not register input listeners or call SSH transport APIs.

The presentation window should stop its refresh timer when closed.
The source terminal remains the only component that determines terminal size.
The special-key display should remain a transient overlay in the lower part of the mirror.
It must not resize the mirrored terminal component.
The presentation window remains capture-friendly and does not contain operator controls.

## Validation Plan

Automated tests should continue to cover `TerminalPanel.visibleText`.
The first presentation slice is primarily Swing composition and should be manually smoke-tested.

Manual validation should cover:

- The menu action is disabled without an active session.
- Opening presentation mode from an active session creates a separate window.
- Terminal output appears in the presentation window after refresh.
- Typing in the presentation window does not send input to the server.
- Resizing or closing the presentation window does not resize or disconnect the source session.

## Consequences

The first slice gives a useful presenter view without forcing a renderer refactor into the same commit.
The visual fidelity is intentionally lower than the main terminal until a styled mirror renderer is implemented.
The architecture remains compatible with a later exact clone because the first implementation is isolated in the app
module.
