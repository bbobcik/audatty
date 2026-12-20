# Terminal Emulation Notes

## Purpose

This document is a practical introduction to terminal emulation for Audatty
development. It is written for a developer who already uses terminals, shells,
SSH, `vim`, `less`, `top`, and similar tools, but has not implemented a terminal
emulator before.

The key idea: a terminal emulator is not just a text area. It is a stateful
interpreter for a bidirectional byte protocol. Remote programs send bytes that
mean "print this text", "move the cursor", "turn text red", "switch to the
alternate screen", "report your cursor position", and many other things. The
terminal sends bytes back for keyboard input, paste, mouse events, terminal
answers, and resize notifications through the surrounding transport.

For Audatty Phase 1, the immediate target is a single SSH shell session that
behaves enough like `xterm-256color` for ordinary shell work and exploratory
use of common full-screen programs.

Diagrams are rendered SVG files for IDE compatibility. Their editable Mermaid
sources live beside them in `doc/tty/diagrams/`.

## Mental Model

### Local Terminal

In a local terminal emulator, the emulator owns the display and keyboard. It
also owns the master side of a pseudoterminal. The shell or application runs on
the slave side and thinks it is talking to a real terminal.

![Local terminal flow](diagrams/local-terminal-flow.svg)

### SSH Terminal

In an SSH terminal, the remote SSH server allocates the pseudoterminal. The SSH
client presents a local terminal emulator and moves byte streams over an SSH
session channel.

![SSH terminal flow](diagrams/ssh-terminal-flow.svg)

The terminal emulator and SSH transport are different concerns:

- The SSH layer opens a session channel, requests a PTY, starts the shell,
  forwards bytes, sends resize messages, and closes resources.
- The terminal layer interprets output bytes into a screen model and encodes
  local input events into bytes expected by the remote application.

## Basic Vocabulary

- Terminal: historically a physical input/output device. In this project it
  usually means the logical device being emulated.
- Terminal emulator: software that behaves like a terminal by interpreting
  terminal control sequences and presenting a screen.
- TTY: Unix term for a terminal device. It comes from teletype history but now
  includes virtual terminals and pseudoterminals.
- PTY: pseudoterminal. A master/slave device pair. The program on the slave side
  sees a terminal; the controller on the master side drives it.
- Line discipline: kernel tty processing between bytes and the application,
  including canonical input, echo, erase, signal characters, and raw mode.
- Shell: a command interpreter such as `bash`, `zsh`, or `fish`; it is not the
  terminal.
- TUI: text user interface application such as `vim`, `less`, `top`, `mc`, or
  `tmux`.
- Cell: one grid position on the terminal screen, usually containing a character
  plus style attributes.
- Cursor: current active cell position where printable output will be placed.
- Viewport: visible rows and columns.
- Scrollback: saved historical lines outside the visible viewport.
- Alternate screen: a separate screen buffer used by many full-screen programs;
  it usually does not contribute to normal shell scrollback.
- Escape sequence: bytes beginning with ESC or C1 controls that command the
  terminal instead of printing literal text.
- CSI: Control Sequence Introducer. In 7-bit form this is `ESC [`.
- OSC: Operating System Command. Commonly used for window title, hyperlinks,
  clipboard operations, and vendor extensions.
- DCS: Device Control String. Used by some advanced protocols and legacy
  terminal features.
- SGR: Select Graphic Rendition. CSI sequences that set text style and colors.
- DEC private mode: sequences usually beginning with CSI `?`, inherited from
  DEC terminals and heavily extended by xterm-like emulators.
- `TERM`: environment variable declaring the terminal type, for example
  `xterm-256color`.
- terminfo: database describing terminal capabilities to applications and
  libraries such as curses/ncurses.

## Why Terminal Emulation Is Stateful

The byte stream does not contain complete screen frames. It contains edits to an
implicit state machine:

- Current cursor row and column.
- Current foreground color, background color, bold, underline, inverse, and
  other attributes.
- Current scroll region.
- Current screen buffer: normal or alternate.
- Current wrap mode and whether the cursor is in a pending wrap state.
- Current character set mappings.
- Current parser state: ground text, escape, CSI parameters, OSC string, DCS
  string, and so on.
- Current input modes: application cursor keys, application keypad, bracketed
  paste, mouse reporting, focus reporting, and vendor keyboard protocols.

This is why a terminal emulator cannot safely process output line by line. A
single control sequence can be split across network packets, SSH channel reads,
or Java buffer boundaries. The parser must consume a continuous byte stream and
preserve partial state between reads.

## Server-To-Client Flow

Server-to-client means remote program output moving toward the local terminal
display.

### SSH Setup

For an interactive SSH terminal, the client normally:

1. Opens an SSH `session` channel.
2. Sends a `pty-req` channel request with terminal type, columns, rows, pixel
   dimensions, and encoded terminal modes.
3. Optionally sends environment variables, usually with care because SSH
   environment setting can be security-sensitive.
4. Sends a `shell` request to start the user's default shell.
5. Reads channel data and feeds it into the terminal parser.

RFC 4254 defines these session-channel operations. In particular, `pty-req`
contains the terminal type, character dimensions, pixel dimensions, and encoded
terminal modes; `shell` starts the user's default shell; session data moves via
SSH channel data packets; and `window-change` reports terminal resize events.

### Remote Application Output

The remote application writes bytes to its stdout/stderr. For a PTY-backed
shell session, stdout and stderr are usually merged by the PTY behavior rather
than remaining as clean separate streams.

The bytes may include:

- UTF-8 encoded printable text.
- C0 controls such as BEL, BS, HT, LF, CR, ESC.
- ESC sequences.
- CSI sequences such as cursor movement, erase, SGR, and mode changes.
- OSC sequences such as title changes and hyperlinks.
- DCS or other string controls.
- Terminal queries that expect the terminal to send a response.

The terminal parser consumes bytes and updates the terminal model. The renderer
then paints the model.

![Server-to-client flow](diagrams/server-to-client-flow.svg)

### Printable Text

In the ground parser state, printable characters are placed at the current
cursor position using the current text attributes. The cursor advances. At the
last column, terminals often enter a pending wrap state rather than immediately
wrapping. This delayed wrap behavior is a common source of incompatibility.

### Control Characters

Common C0 controls:

- NUL: ignore.
- BEL: bell; often audible, visual, or ignored.
- BS: move cursor left one column, within row bounds.
- HT: move to next tab stop.
- LF, VT, FF: move down, usually scrolling if at bottom margin.
- CR: move to column 1.
- ESC: start an escape sequence.
- CAN/SUB: cancel a partially parsed escape/control sequence in many terminal
  families.

Newline behavior is not universally "CR plus LF". Many Unix programs output LF
and rely on terminal modes or application conventions. Mis-handling CR/LF is an
easy way to create stair-stepped output or overwritten prompts.

### CSI Sequences

CSI sequences are the main family of terminal commands. The common 7-bit form is
`ESC [` followed by optional private markers, parameters, intermediate bytes,
and a final byte.

Examples:

- `ESC [ 31 m`: set foreground color red.
- `ESC [ 0 m`: reset SGR attributes.
- `ESC [ 2 J`: erase display.
- `ESC [ H`: move cursor home.
- `ESC [ ? 25 l`: hide cursor, a DEC private mode.
- `ESC [ ? 1049 h`: enter alternate screen in xterm-like terminals.

A robust parser should not assume every CSI has numeric parameters. It should
preserve enough structure to distinguish private markers such as `?`, missing
parameters, zero parameters, colon-separated subparameters, and unknown final
bytes.

### SGR Attributes And Colors

SGR is a CSI family ending in `m`.

Typical groups:

- `0`: reset.
- `1`, `2`, `3`, `4`, `5`, `7`, `8`, `9`: bold, faint, italic, underline,
  blink, inverse, invisible, strikethrough.
- `22`, `23`, `24`, `25`, `27`, `28`, `29`: reset individual attributes.
- `30`-`37`, `40`-`47`: 8-color foreground/background.
- `90`-`97`, `100`-`107`: bright 8-color foreground/background.
- `38;5;n`, `48;5;n`: 256-color foreground/background.
- `38;2;r;g;b`, `48;2;r;g;b`: truecolor foreground/background.

Phase 1 can target 8-color and 256-color behavior first. Truecolor can be
parsed or ignored explicitly, but should not silently corrupt parser state.

### OSC Sequences

OSC sequences are string commands. The common 7-bit form is `ESC ]`, terminated
by BEL or ST (`ESC \`).

Common OSC uses:

- Window title/icon title.
- Current working directory hints.
- OSC 8 hyperlinks.
- OSC 52 clipboard access.
- Color palette queries and updates.

OSC handling has security and privacy implications. Clipboard operations,
hyperlinks, and local file/path metadata should be treated deliberately, not as
free text.

### Terminal Queries And Responses

Applications can ask the terminal questions. Examples include:

- Device Attributes (DA): "what terminal are you?"
- Device Status Report (DSR): "what is your cursor position?"
- XTerm capability or color queries.

The response is client-to-server data. If a program sends a query and waits for
an answer, failing to answer may cause odd delays or degraded behavior. However,
lying about capabilities is worse: applications may start using sequences the
terminal does not actually implement.

For Phase 1, prefer a small, honest response set. Document unsupported queries.

### Alternate Screen

Many full-screen programs switch to an alternate screen when they start and
return to the normal screen when they exit. In xterm-like terminals this is
commonly controlled by private modes such as `?1049`.

Expected behavior:

- Normal shell output remains in normal screen and scrollback.
- Full-screen application output goes to alternate screen.
- Exiting the application restores the previous normal screen.
- Scrollback behavior while alternate screen is active varies by terminal.

Alternate screen mistakes are highly visible: `vim` leaves junk in scrollback,
`less` does not restore the prompt, or scrollback disappears unexpectedly.

## Client-To-Server Flow

Client-to-server means local user input and terminal responses moving toward the
remote program.

### SSH Input

For a shell session, Audatty writes input bytes to the SSH channel. The remote
PTY receives those bytes as if typed on a terminal.

![Client-to-server flow](diagrams/client-to-server-flow.svg)

### Text Input

Printable text should normally be encoded as UTF-8 bytes. The terminal emulator
does not echo typed characters locally unless it is deliberately implementing a
local line editor. In normal SSH shell sessions, echo comes from the remote
PTY/application.

This distinction matters:

- In canonical mode, the remote line discipline may echo input and process
  erase/kill characters.
- In raw mode, full-screen applications receive bytes directly and draw their
  own UI.

### Special Keys

Special keys are encoded as control bytes or escape sequences. Typical examples:

- Enter: often CR (`0x0D`), sometimes LF or CRLF depending on mode.
- Tab: HT (`0x09`).
- Escape: ESC (`0x1B`).
- Backspace: either DEL (`0x7F`) or BS (`0x08`), depending on terminal settings.
- Delete: commonly `ESC [ 3 ~`.
- Arrow keys: normal cursor mode often `ESC [ A/B/C/D`; application cursor mode
  often `ESC O A/B/C/D`.
- Function keys: families of `ESC O ...` and `ESC [ ... ~` sequences, varying
  by terminal family.

Keyboard encoding is one of the oldest compatibility traps. Some key chords are
inherently ambiguous in legacy terminal protocols:

- Tab and Ctrl+I both map to `0x09`.
- Enter and Ctrl+M both map to `0x0D`.
- Escape and Ctrl+[ both map to `0x1B`.
- Backspace and Ctrl+H can both map to `0x08`.
- Alt/meta is often encoded by prefixing ESC, which is ambiguous with a real
  Escape key followed by another key.

Modern protocols such as the kitty keyboard protocol try to solve these
ambiguities, but they require application opt-in and are not part of a basic
`xterm-256color` Phase 1 target.

### Paste

Plain paste sends the pasted text as if typed quickly. This can be dangerous for
multiline paste because shells execute lines as soon as newline bytes arrive.

Bracketed paste is an xterm-style extension:

- Application enables it with `CSI ? 2004 h`.
- Application disables it with `CSI ? 2004 l`.
- Terminal wraps pasted data with `ESC [ 200 ~` and `ESC [ 201 ~`.

This lets shells and editors distinguish paste from typing. Phase 1 can support
plain paste first, but bracketed paste is important for a safer usable client.

### Mouse Events

Mouse reporting is normally disabled. Applications enable modes such as X10,
normal tracking, button-event tracking, any-event tracking, and SGR extended
coordinates. When enabled, the terminal sends mouse press, release, drag, and
wheel events as escape sequences.

Mouse support is not needed for a minimal shell prototype, but later terminal
fidelity work should treat it as an input protocol, not as Swing-only behavior.

### Terminal Responses

When the terminal answers DA, DSR, color, capability, or clipboard queries, those
answers are just input bytes sent back over the same channel as keyboard input.
The input encoder therefore needs a path for both user-generated input and
parser-generated replies.

### Resize

Resize is not normally encoded as stdin bytes. In SSH, the client sends the SSH
`window-change` channel request with new columns, rows, and optional pixel
dimensions. The remote kernel/application typically receives SIGWINCH or can
observe the new terminal size.

Audatty should derive rows and columns from the rendered terminal cell size, not
from Swing pixels alone.

## Terminal Modes And Line Discipline

The remote PTY has modes that affect how input and output behave. Important
concepts:

- Canonical mode: input is line-buffered. The application receives a line after
  Enter or EOF. Erase and kill characters are processed by the line discipline.
- Noncanonical/raw mode: input is available byte-by-byte or according to
  `VMIN`/`VTIME`; full-screen programs use this.
- Echo: terminal input is echoed by the remote side. Shell prompts usually rely
  on this.
- Signal characters: Ctrl+C, Ctrl+\, and Ctrl+Z may generate signals rather
  than being delivered as ordinary bytes in canonical-ish modes.
- Output post-processing: LF may be mapped to CRLF and other translations may
  occur depending on modes.
- XON/XOFF: Ctrl+S/Ctrl+Q software flow control may be active.

For Audatty, many of these modes are remote concerns managed by the SSH server
and remote OS. But the client influences initial PTY modes through SSH `pty-req`
and must avoid local behavior that fights the remote line discipline.

## Terminal Description And Capability Discovery

Applications do not usually hard-code every sequence. Curses-style applications
look at `TERM` and terminfo.

![Terminfo contract](diagrams/terminfo-contract.svg)

This creates a three-way contract:

1. The client declares a terminal type such as `xterm-256color`.
2. The remote host has a terminfo entry for that type.
3. The terminal emulator actually implements the behavior implied by that entry.

Problems arise when any side lies or is missing:

- `TERM=xterm-256color` but the emulator implements only VT100.
- Remote host lacks the `xterm-256color` terminfo entry.
- Application uses hard-coded xterm extensions not represented in terminfo.
- Terminal supports a feature but terminfo does not advertise it.
- Multiplexers rewrite `TERM` to `screen`, `screen-256color`, `tmux`, or
  `tmux-256color`, changing what applications emit.

For Phase 1, `xterm-256color` is a useful target because it is widely expected,
but the implementation should be explicit about which xterm behaviors are
implemented.

## Major Variants And Families

### ECMA-48 / ISO 6429 / ANSI

ECMA-48 defines coded control functions for character-imaging devices. It is
the standards root for many control functions and the reason people casually say
"ANSI escape codes". It does not define every behavior used by modern terminal
emulators, and it leaves room for implementation choices.

### DEC VT Family

The DEC VT100 made ANSI-style terminal control broadly influential. Later
terminals such as VT102, VT220, VT320, VT420, and VT520 added features and
private modes. Much of modern terminal behavior is DEC-compatible or
DEC-inspired rather than purely ECMA-48.

Important DEC-derived concepts:

- Private modes using CSI `?`.
- Application cursor/keypad modes.
- Character sets such as line drawing.
- Device attributes and status reports.
- Origin mode and scroll regions.

### XTerm

XTerm is the central de facto reference for Unix GUI terminal emulators. It
started as a VT102/Tektronix emulator for X and grew to implement many VT220 and
later DEC features plus xterm-specific extensions.

`xterm`, `xterm-color`, `xterm-256color`, and related terminfo entries influence
what many applications expect from modern terminals.

### Linux Console

The Linux virtual console has its own behavior. It implements a large subset of
VT102 and ECMA-48 plus Linux-specific private sequences. It is not identical to
xterm. Programs should normally use terminfo rather than hard-code Linux console
sequences.

### Windows Console / ConPTY / Windows Terminal

Modern Windows console support includes virtual terminal sequences inspired by
VT100 and xterm behavior. It is mode-gated through Windows console APIs and is
not identical to Unix PTY behavior. Windows Terminal and ConPTY improve
compatibility but still have platform-specific edges.

### Terminal Multiplexers: screen And tmux

`screen` and `tmux` sit between applications and the real terminal. They emulate
a terminal toward applications and emit sequences toward the outer terminal.

Consequences:

- Applications inside tmux may see `TERM=tmux-256color` or `screen-256color`.
- tmux may translate, suppress, or synthesize sequences.
- Some outer-terminal features need tmux passthrough or configuration.
- tmux control mode is a separate text protocol useful for native integration,
  but it is not the same as ordinary terminal emulation.

### Modern Extension Families

Modern terminal emulators add features that exceed basic xterm behavior:

- 24-bit truecolor SGR.
- Bracketed paste.
- Xterm SGR mouse reports for press, release, drag, and wheel events.
- Focus in/out reporting.
- OSC 8 hyperlinks.
- OSC 52 clipboard.
- Sixel graphics.
- iTerm2 image protocol.
- Kitty graphics protocol.
- Kitty keyboard protocol.
- Extended color and capability queries.

These extensions are not uniformly supported. Implement them only when there is
a clear target behavior and fallback story.

## Typical Problem Areas

### TERM Mismatch

If `TERM` advertises more than the emulator supports, applications emit
unsupported sequences. If `TERM` advertises too little, applications avoid
features that actually work. `xterm-256color` is useful but comes with real
obligations.

### Partial And Split Sequences

Network reads can split `ESC [ 3 1 m` into arbitrary chunks. The parser must
preserve state across chunks and process byte-by-byte or through an equivalent
streaming state machine.

### Unknown Sequences

Unknown controls should be skipped safely without corrupting the screen or
parser state. String controls such as OSC and DCS need bounded accumulation to
avoid memory abuse.

### Last-Column Wrapping

Terminals commonly delay wrapping until the next printable character after the
last column. Getting this wrong breaks prompts, progress bars, and full-screen
layout.

### Scroll Regions

Programs can set top/bottom margins and scroll only part of the screen. This is
common in full-screen TUIs. A terminal that only scrolls the whole screen will
look wrong.

### Alternate Screen And Scrollback

Normal scrollback and alternate-screen content have different expectations.
Full-screen applications should not usually fill the user's shell scrollback
with every repaint.

### Character Width

Unicode display width is difficult:

- Some characters occupy two columns.
- Combining marks occupy no independent column but modify a base character.
- Emoji presentation can affect width.
- Ambiguous-width characters vary by locale and terminal policy.
- Font fallback can render differently from the terminal's width model.

Unicode East Asian Width is useful background, but Unicode explicitly warns that
modern terminal emulators need tailoring; it is not an off-the-shelf answer for
all terminal width decisions.

Audatty currently uses an internal deterministic width policy.
Combining and enclosing marks are zero-width and attach to the preceding cell.
Common East Asian wide ranges, CJK ideographs, Hangul syllables, fullwidth forms,
and emoji ranges occupy two cells.
Ambiguous-width characters remain narrow.

### Grapheme Clusters

A user-perceived character may be multiple Unicode code points. Examples include
letter plus combining accent, emoji plus variation selector, and zero-width
joiner emoji sequences. Terminal cells, cursor movement, selection, and deletion
can disagree unless the emulator has a clear policy.

Audatty supports combining marks on a base cell and reserves continuation cells
for width-2 characters.
Full grapheme cluster shaping, including complete zero-width-joiner emoji
sequence handling, remains a known limitation.

### Legacy Character Sets

VT terminals support G0/G1 character set selection and line drawing characters.
Many applications still rely on DEC Special Graphics through terminfo. In a
UTF-8 terminal, these need to map to Unicode box drawing or similar glyphs.

### Backspace And Delete

Backspace may send BS or DEL. Delete usually sends an escape sequence. Remote
settings such as `stty erase` and application expectations must line up with
the terminal's key encoding.

### Escape Timing

Because Alt/meta may be encoded as ESC prefix, applications often use a timeout
to distinguish Escape alone from Alt+key. Network latency makes this imperfect.

### Application Cursor And Keypad Modes

Applications can request different cursor/keypad encodings. If the terminal
ignores these modes, arrow keys or keypad keys can stop working in `vim`,
`less`, shells, or TUIs.

### Color Semantics

Bold-as-bright, bright color ranges, default foreground/background, inverse
video, background color erase, palette changes, and truecolor fallback differ
across terminals.

### Clipboard And OSC 52

OSC 52 can set or query the local clipboard. This can be useful over SSH, but it
is also security-sensitive because remote programs should not silently read or
overwrite local clipboard contents.

### Flow Control

Ctrl+S and Ctrl+Q may be terminal flow control or application input. SSH also
has channel window flow control. Keep these concepts separate.

### Latency And Throughput

A terminal emulator must handle both interactive latency and large output bursts
such as `cat` on a large file. Expensive per-cell repainting, unbounded
scrollback, and parser allocation hot spots become visible quickly.

### Resize Races

Resize involves local pixels, cell metrics, rows/columns, SSH `window-change`,
remote SIGWINCH, application redraw, and terminal output. There can be stale
frames from the old size after the local UI already resized.

### Security Boundaries

Terminal output is active content. Treat these carefully:

- Clipboard operations.
- Hyperlinks.
- Window title changes.
- File/path notifications.
- Desktop notifications.
- Any extension that can read local state or trigger local actions.

## Parser Architecture Notes

A maintainable terminal parser usually has these pieces:

- Byte decoder: handles UTF-8 and malformed input policy.
- Control parser: recognizes C0, ESC, CSI, OSC, DCS, and related states.
- Dispatcher: maps parsed controls to terminal operations.
- Terminal model: owns screen buffers, cursor, attributes, scroll regions, tab
  stops, modes, and scrollback.
- Dirty-region tracker: records what needs repainting.
- Renderer: paints cells without changing terminal semantics.
- Input encoder: maps local input events to terminal input bytes based on
  active modes.

Keep parsing and rendering separate. A parser should be testable without Swing,
fonts, SSH, wall-clock time, or real network I/O.

## Phase 1 Suggested Minimal Support

For Audatty Phase 1, a reasonable first target is:

- UTF-8 printable text with replacement for malformed bytes.
- C0 controls: NUL, BEL, BS, HT, LF, VT, FF, CR, ESC, CAN, SUB.
- CSI parser with private marker and parameter support.
- Cursor movement: CUU, CUD, CUF, CUB, CNL, CPL, CHA, CUP.
- Erase: ED, EL.
- SGR: reset, bold, underline, inverse, 8-color, bright color, 256-color,
  default foreground/background.
- Scrolling and scrollback.
- Tab stops at conventional 8-column positions.
- Basic DEC private modes needed by common applications: cursor visibility,
  application cursor keys, alternate screen if practical.
- Resize of screen model with deterministic behavior.
- Keyboard input for printable text, Enter, Tab, Escape, Backspace, Delete,
  arrows, Home/End, Page Up/Page Down, and function keys if straightforward.
- SSH `window-change` on resize.
- Conservative handling for OSC: parse and ignore most, optionally support title
  setting later with sanitization.

Explicitly defer unless needed during validation:

- Mouse reporting.
- Truecolor rendering.
- OSC 52 clipboard.
- OSC 8 hyperlinks.
- Kitty keyboard protocol.
- Sixel or image protocols.
- Full Unicode grapheme correctness.
- Full DEC character set switching.
- Full VT220 or later compatibility.

## Testing Strategy

Good terminal tests are stream-oriented and deterministic.

Useful test categories:

- Parser chunking: same byte stream split at every possible position yields the
  same final model.
- Printable text and cursor movement.
- CR, LF, CRLF, wrapping, and pending wrap.
- Scrollback and scroll regions.
- SGR combinations and resets.
- Unknown CSI/OSC/DCS recovery.
- Alternate screen enter/exit.
- Resize behavior.
- Input encoding in normal and application cursor modes.
- Query response behavior for supported queries.

Use small fixtures that show the screen as text plus attributes. Avoid tests
that depend on fonts, Swing painting, real time, locale, timezone, filesystem,
or network unless the test explicitly covers that concern.

## Phase 2 Additions

Phase 2 keeps the terminal single-session but improves daily interaction:

- Bracketed paste mode (`CSI ? 2004 h` / `CSI ? 2004 l`) is tracked by the
  terminal parser and used by Swing paste handling.
- Multiline paste behavior is controlled by user preference: confirm, reject,
  or paste immediately.
- Application cursor-key mode (`CSI ? 1 h` / `CSI ? 1 l`) is tracked for input
  encoding.
- Swing input encoding covers common function keys and modified cursor keys.
- Special-key handling is modal: cursor, navigation, and function keys can be
  sent to the server or released for application handling.
- The Swing terminal panel supports configurable font, theme, cursor style, and
  paste policy.
- The application status reports whether the active terminal buffer is the main
  or alternate screen and whether special keys are application-controlled or
  server-bound.

## Phase 3 Additions

Phase 3 extends terminal behavior required by multi-session daily use:

- Full-screen pagers receive additional screen update support: reverse index
  (`ESC M`), index (`ESC D`), next line (`ESC E`), insert line (`CSI L`),
  delete line (`CSI M`), scroll up (`CSI S`), and scroll down (`CSI T`).
- Alternate-screen scrolling no longer contributes to main scrollback.
- Control-key input such as `Ctrl-B` and `Ctrl-D` is governed by the same
  special-key mode as navigation/function keys: when special keys are sent to
  the server, terminal-focused application accelerators yield to the terminal;
  when disabled, application accelerators can take effect.
- The Swing terminal panel supports configurable font rendering mode: normal,
  antialias, or clear-type style LCD antialiasing.

Still deferred after Phase 2:

- Terminal title sequence handling.
- Mouse reporting in the main terminal client.
- Full Unicode grapheme and ambiguous-width behavior.
- Full xterm compatibility.

## Terminal Fidelity Additions (ATY-25)

### Keyboard And Clipboard

- The terminal panel consumes every key event it encodes, so window accelerators and menu mnemonics never fire for keys that were already sent to the server.
- After a handled key press, the panel suppresses the following key-typed event, so Alt+letter sends `ESC letter` once and application keypad keys are not followed by their digit.
- Alt+Shift+letter sends ESC followed by the uppercase letter.
- AltGr chords arrive as Ctrl+Alt key presses that the encoder ignores, so the layout's character (for example `@` or `\` on a Czech keyboard) is typed normally.
- Shift+Tab sends backtab (`CSI Z`) and Insert sends `CSI 2 ~`.
- Ctrl+Shift+letter is reserved for application shortcuts and is not sent as a control character.
- Copy is Ctrl+Shift+C or Ctrl+Insert, and paste is Ctrl+Shift+V or Shift+Insert, so Ctrl+C and Ctrl+V reach the remote application.
- Main-window accelerators whose plain Ctrl form is a terminal control character (new connection, disconnect, reconnect, close session, copy, paste, focus tree, exit) use Ctrl+Shift.

### Session Input Path

The SSH reader delivers ordered output through a bounded queue.
Swing processes short batches on the event dispatch thread and updates the session status when the screen mode changes.
When the queue fills, the SSH reader waits for space so terminal bytes stay in order.

- Terminal input, anti-idle writes, and window-change requests are queued per session and written by one virtual thread, so a blocked SSH channel never stalls the Swing event dispatch thread.
- The queue is bounded; when it is full, new input is dropped and logged instead of blocking the UI.
- Closing a session closes its coordinator, which disconnects the SSH session and stops the connection, anti-idle, and writer threads.
- Reconnect reuses the anti-idle, keepalive, and port-forwarding settings of the original public-key connection.
- A port-forwarding rule that cannot be started is reported as a diagnostic for that rule; the shell connection and the remaining rules continue.

### Scrollback Viewing

`Session > Find and Capture > Find in Terminal` (`Ctrl+Shift+F`) searches literal, case-sensitive text in the live main screen and retained history.
Next and Previous wrap through the retained rows, and a match is selected in the terminal viewport.
Search is local to the selected session and matches within individual rows and within the current viewport width.
Search does not send input to the remote shell.

- The terminal panel reserves a vertical scrollbar on its right edge that spans scrollback plus the visible rows.
- On the main screen without mouse tracking, the mouse wheel scrolls the view three lines per notch.
- Shift+PageUp and Shift+PageDown page through scrollback on the main screen; in the alternate screen they are sent to the application.
- Keyboard input and paste return the view to the live screen.
- While the view is scrolled back, new output keeps the viewed history lines in place; at the bottom, the view follows output.
- `TerminalScreen` exposes stable absolute line numbers (`scrolledLineCount()`, `lineCellAt(...)`), so selection and copy work on history lines and survive further output.
- Alternate scroll mode (`CSI ? 1007 h/l`) is enabled by default: in the alternate screen without mouse tracking, the wheel sends three cursor-up or cursor-down key sequences per notch, honoring application cursor-key mode.
- With mouse tracking active, the wheel is reported to the application; Shift+wheel scrolls locally.

### Parser State Machine

- ESC and CSI sequences follow the DEC/xterm state machine: a CSI collects an optional private prefix (`<`, `=`, `>`, `?`), numeric parameters with colon subparameters, and intermediate bytes before the final byte.
- The prefix and intermediates are part of the command identity, so `CSI > 4 ; 2 m` (modifyOtherKeys) is not SGR and `CSI ? u` (kitty keyboard query) is not restore-cursor.
- C0 controls inside an escape or control sequence are executed without aborting it; CAN and SUB cancel the sequence; ESC aborts it and starts a new escape sequence.
- Inside OSC, DCS, APC, and PM strings, ESC followed by anything other than `\` abandons the string and starts a new escape sequence.
- Output is decoded as UTF-8, so bytes `0x80-0x9F` (including `0x9C`) are continuation bytes, never C1 controls or string terminators; C1 code points decoded from UTF-8 are ignored.
- Printable text is batched per chunk and per control boundary instead of per byte.

### Modes, Charsets, And Attributes

- SGR supports bold, faint, italic, underline styles (`4`, `4:0`-`4:5`, `21` double), blink (`5`, `6`, `25`), inverse, conceal (`8`, `28`), strikethrough, overline (`53`, `55`), and colors in the semicolon form (`38;5;n`, `38;2;r;g;b`) and the colon form (`38:5:n`, `38:2::r:g:b`, tolerating `38:2:r:g:b`).
- Underline color (`58`) is parsed so its arguments do not leak into other attributes, but it is not rendered.
- The renderer uses the xterm 256-color palette (16 ANSI colors, 6x6x6 cube, 24-step grayscale) and draws faint, concealed, overlined, double, curly, dotted, and dashed text.
- Charsets: `ESC ( 0` and the G1-G3 equivalents designate DEC Special Graphics, `ESC ( B` designates ASCII, and SO/SI switch between G1 and G0.
- REP (`CSI b`), RIS (`ESC c`), DECSTR (`CSI ! p`), DECALN (`ESC # 8`), IRM (`CSI 4 h/l`), DECAWM (`CSI ? 7 h/l`), and DECOM (`CSI ? 6 h/l`) are implemented.
- Tab stops are configurable with HTS (`ESC H`) and TBC (`CSI g`, `CSI 3 g`); CHT (`CSI I`) and CBT (`CSI Z`) move by tab stops.
- DECSC/DECRC (`ESC 7`/`ESC 8`, `CSI s`/`CSI u`) save and restore the cursor position, text attributes, charsets, wrap state, and origin mode, separately for the main and alternate screens.
- Mode 1049 saves the cursor, switches to a cleared alternate screen, and restores the cursor when leaving.
- `CSI 3 J` clears scrollback.

### Host Replies, Title, And Bell

- The parser answers queries through a `TerminalHostResponder`; the Swing panel sends replies as `TERMINAL_REPLY` input, which the session writes without treating it as user typing.
- Supported queries: DA1 (`CSI c`, `ESC Z`) answers `CSI ? 62 ; 22 c`, DA2 (`CSI > c`) answers `CSI > 1 ; 10 ; 0 c`, XTVERSION (`CSI > q`) answers `DCS > | Audatty ST`, DSR 5 and 6 (CPR, also the DEC-private `CSI ? 6 n`), DECRQM for ANSI and DEC private modes, XTWINOPS 18 (text area size), and OSC 10/11/12 color queries answered from the active theme.
- OSC 0 and 2 set the session's remote title, which the connection tree shows next to the session name; OSC 1 (icon title) is ignored.
- BEL outside a string control shows a short visual flash and notifies bell listeners.
- When SGR mouse mode 1006 is off, mouse reports use the legacy X10/normal encoding (`CSI M Cb Cx Cy`); positions beyond column or row 223 cannot be encoded and are dropped.

## Shell Integration

Use a shell integration approved for the target host and enable the part that emits OSC 133.
Audatty reads marks from the SSH terminal output as the shell redraws its prompt and runs commands.

| Marker | Emit it when |
|---|---|
| `OSC 133 ; A ST` | The prompt starts. |
| `OSC 133 ; B ST` | The prompt ends and command entry starts. |
| `OSC 133 ; C ST` | Command output is about to begin. |
| `OSC 133 ; D ; <exit-code> ST` | Command output ends and the exit code is known. |

Use `ESC ]` for `OSC` and either `BEL` or the byte pair `0x1b 0x5c` for `ST`.
Run a short command that displays a line, then open **Session → Find and Capture → Command History** to check that the range and exit code appear.
Use **Session → Find and Capture → Capture Terminal** to capture the currently visible screen or, when available, the retained scrollback and live screen together.
**Scrollback and screen** is available on the main screen when retained history exists.
**Export…** writes the complete selected capture as plain text or HTML, even when the preview is shortened.
**Copy** supports up to 16,777,216 UTF-16 code units per clipboard format, so use **Export…** for larger captures.
The marks and any working-directory reports come from terminal output and count as advisory context.
SSH peer verification and credential release use their own checks.

See [iTerm2's FinalTerm sequence reference](https://iterm2.com/3.6/documentation-escape-codes.html#ftcs_prompt) for the OSC 133 format.

## References

- [RFC 4254: The Secure Shell (SSH) Connection Protocol](https://datatracker.ietf.org/doc/html/rfc4254)
- [ECMA-48: Control Functions for Coded Character Sets](https://ecma-international.org/publications-and-standards/standards/ecma-48/)
- [XTerm Control Sequences](https://invisible-island.net/xterm/ctlseqs/)
- [Digital VT100 User Guide, Programmer Information](https://vt100.net/docs/vt100-ug/chapter3.html)
- [Linux `pty(7)` manual page](https://www.man7.org/linux/man-pages/man7/pty.7.html)
- [Linux `console_codes(4)` manual page](https://man7.org/linux/man-pages/man4/console_codes.4.html)
- [Linux `terminfo(5)` manual page](https://man7.org/linux/man-pages/man5/terminfo.5.html)
- [Windows Console Virtual Terminal Sequences](https://learn.microsoft.com/en-us/windows/console/console-virtual-terminal-sequences)
- [Unicode Standard Annex #11: East Asian Width](https://www.unicode.org/reports/tr11/)
- [Kitty Keyboard Protocol](https://sw.kovidgoyal.net/kitty/keyboard-protocol/)
- [Kitty Graphics Protocol](https://sw.kovidgoyal.net/kitty/graphics-protocol/)
- [tmux Control Mode](https://github.com/tmux/tmux/wiki/Control-Mode)
