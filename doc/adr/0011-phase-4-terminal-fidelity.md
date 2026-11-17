# ADR 0011: Phase 4 Terminal Fidelity And Linux TTY Completeness

## Status

Accepted

## Date

2026-05-29

## Context

ADR 0001 defines Phase 4 as terminal fidelity and Linux TTY completeness.
Earlier phases made the terminal usable for normal shell workflows and common full-screen tools.
The remaining fidelity gaps should be closed in reviewable slices because terminal emulation changes are high-risk
deterministic state-machine work.

The current terminal core already supports alternate screen buffers, bracketed paste, basic SGR styles, 16-color and
256-color indexed colors, common cursor movement, basic selection, and special-key routing.
The Swing renderer already understands RGB colors through `TerminalColor.Rgb`, but the parser does not yet emit them
from truecolor SGR sequences.
Mouse reporting is not yet modeled or emitted.

## Decision

Phase 4 will be implemented as several subphases.
The first subphase implements truecolor SGR parsing and xterm SGR mouse reporting.
Later subphases cover captured-stream regression fixtures, keyboard protocol expansion, Unicode width handling, and
remaining parser fidelity.

Mouse reporting is represented in terminal core state.
The parser updates this state from xterm private modes.
The Swing terminal panel consults that state when handling mouse events.
When mouse reporting is active, ordinary mouse events are sent to the remote terminal.
Shift-modified mouse gestures remain available for local selection.

## Feature List

- Parse `38;2;r;g;b` and `48;2;r;g;b` truecolor SGR sequences.
- Preserve existing 16-color and 256-color SGR behavior.
- Track xterm mouse reporting modes in terminal core state.
- Track SGR mouse coordinate encoding mode.
- Parse private modes `1000`, `1002`, `1003`, and `1006`.
- Emit SGR mouse press, release, wheel, and drag sequences from Swing.
- Keep local selection available with Shift when mouse reporting is active.
- Add deterministic tests for truecolor parsing and mouse sequence encoding.
- Add JavaDoc for public terminal mouse APIs introduced in this phase.
- Add logging for emitted mouse-reporting input.
- Document terminal fidelity progress and known remaining gaps.

## Out Of Scope

- Full Unicode grapheme cluster rendering.
- Captured-stream fixture corpus.
- Kitty keyboard protocol.
- ModifyOtherKeys.
- Focus-in/focus-out event reporting.
- DEC locator reporting.
- Pixel-coordinate mouse reporting.
- Exact styled presentation-mode mirror.

## Subphases

### Phase 4A: Truecolor And SGR Mouse Reporting

**Completed.** `TerminalParserTest` and `TerminalMouseEncoderTest` cover the delivered SGR behavior.

Implement truecolor SGR parsing and SGR mouse reporting.
Add tests and documentation.
This subphase should land as one commit.

### Phase 4B: Captured Stream Regression Harness

**Completed.** `CapturedTerminalStreamTest` replays terminal stream fixtures.

Add a fixture format for captured terminal streams and expected screen snapshots.
Use it for high-risk parser behavior such as alternate screen transitions and common TUI output.
This subphase should land as one commit.
The initial fixture format is Java test data rather than external files so expected snapshots stay easy to review with
the parser tests.

### Phase 4C: Keyboard Protocol Expansion

**Baseline xterm expansion completed.** `TerminalInputEncoderTest` covers the implemented modifier and keypad sequences.

Fill remaining xterm keyboard sequence gaps for modified function keys, keypad behavior, and related protocol
expectations.
This subphase should land as one or more commits depending on surface area.
The first Phase 4C slice adds xterm modified function and editing-key sequences and application keypad mode.
The keyboard encoder also emits modified cursor sequences such as `Ctrl+Left` and `Ctrl+Right` using xterm modifier
parameters.
Alt-modified printable digits and letters are emitted as escape-prefixed printable input for common terminal shortcuts
such as tmux window selection.

### Phase 4D: Unicode Width And Rendering

**Cell-width policy completed.** `TerminalUnicodeWidthTest` covers the implemented policy.

Define and implement the Unicode cell-width policy for combining marks, wide characters, emoji, and ambiguous-width
characters.
This subphase may need a follow-up ADR if the chosen width library changes dependencies.
The implemented Phase 4D slice uses an internal deterministic width policy, keeps ambiguous-width characters narrow,
stores combining marks on the preceding cell, and reserves continuation cells for width-2 characters.
Full grapheme-cluster shaping remains a future terminal-fidelity item.

## Implementation Notes

Terminal mouse state belongs in `:terminal:core`.
Mouse input encoding belongs in `:terminal:swing`.
The SSH transport must remain unaware of Swing events.
The parser and encoder must remain deterministic and unit-testable.

## Validation Plan

Automated validation should cover:

- Truecolor foreground and background SGR parsing.
- 256-color SGR behavior after truecolor changes.
- Mouse private-mode parsing.
- SGR mouse press, release, drag, and wheel encoding.
- Modified cursor-key encoding.
- Alt-modified printable key encoding.
- Shift-modified local selection remains possible when mouse reporting is active.

Manual validation should cover:

- Run a mouse-aware TUI such as `vim`, `less -S`, or `tmux`.
- Confirm mouse clicks and wheel movement are received when mouse reporting is enabled.
- Confirm Shift-drag still selects local text.
- Confirm truecolor output renders using RGB colors.

## Consequences

This improves compatibility with modern TUI applications without broad parser churn.
Mouse reporting changes local selection behavior only while a remote application explicitly enables mouse reporting.
The remaining terminal-fidelity work is intentionally left for later phases when it exceeds the Phase 4 scope.
Full grapheme-cluster shaping, Kitty keyboard protocol, ModifyOtherKeys, focus reporting, and DEC locator reporting
remain known gaps.
