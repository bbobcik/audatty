# Terminal Protocol Capabilities Wishlist for a Modern SSH Client

## 1. Purpose

This document captures terminal-protocol and terminal-emulator capabilities that can provide additional value in a modern SSH client, especially one aimed at DevOps engineers, SREs, platform engineers, and developers.

The central idea is that a terminal should not be treated merely as a grid of painted characters. Modern terminal escape sequences can provide semantic metadata about:

* shell prompt boundaries
* command execution state
* current working directory
* hyperlinks
* clipboard operations
* paste boundaries
* focus state
* mouse events
* keyboard modifiers
* rendering synchronization
* inline graphics
* terminal feature negotiation

These capabilities can support higher-level SSH-client features such as:

* prompt-idle detection
* command transcript segmentation
* safe paste inspection
* SFTP panel following shell directory
* clickable incident/build/file links
* privileged-shell warnings
* native tmux pane state
* terminal health diagnostics
* better TUI/editor compatibility

## 2. Design Principles

### 2.1 Treat Terminal Escape Sequences as Structured Events

The terminal parser should not merely mutate a screen buffer. It should emit structured semantic events where appropriate.

Example:

```text
OSC 133;B
```

should not just be ignored as a non-printing control sequence. It should update a shell-session state model:

```text
PROMPT_IDLE
```

### 2.2 Keep Rendering and Semantics Separate

The terminal emulator should maintain at least two conceptual models:

```text
Terminal rendering model:
    cells
    cursor
    attributes
    scrollback
    alternate screen

Terminal semantic model:
    prompt markers
    command ranges
    cwd
    hyperlinks
    clipboard requests
    focus state
    paste boundaries
    privilege hints
```

### 2.3 Remote Output Is Not Trusted

All terminal control sequences arrive from the remote process and must be treated as untrusted input.

The client should enforce:

* payload size limits
* parsing time limits
* clipboard permissions
* hyperlink safety
* image memory limits
* no automatic local file writes
* no automatic browser/file opening

### 2.4 Progressive Enhancement

The client should remain usable with ordinary shells and legacy hosts.

Modern features should be additive:

```text
No shell integration:
    basic terminal works

OSC 133 available:
    command segmentation works

OSC 7 available:
    current directory tracking works

OSC 52 allowed:
    clipboard integration works

tmux control mode available:
    native tmux pane semantics work
```

## 3. Capability Index

| ID          | Capability                                    |   Priority |  Complexity |
| ----------- | --------------------------------------------- | ---------: | ----------: |
| TERM-WL-001 | Robust terminal parser foundation             |   Critical |        High |
| TERM-WL-002 | OSC 133 shell integration                     |       High |      Medium |
| TERM-WL-003 | OSC 7 current working directory tracking      |       High |  Low-Medium |
| TERM-WL-004 | OSC 8 hyperlinks                              |       High |      Medium |
| TERM-WL-005 | OSC 52 clipboard integration with permissions |       High |      Medium |
| TERM-WL-006 | Bracketed paste and paste inspection          |   Critical |      Medium |
| TERM-WL-007 | Focus in/out events                           |     Medium |         Low |
| TERM-WL-008 | Mouse reporting modes                         |       High |      Medium |
| TERM-WL-009 | Enhanced keyboard reporting                   |     Medium |        High |
| TERM-WL-010 | Synchronized output / synchronized updates    |     Medium |      Medium |
| TERM-WL-011 | Inline graphics support                       | Low-Medium |        High |
| TERM-WL-012 | Terminal capability queries and reporting     |     Medium |      Medium |
| TERM-WL-013 | Cursor shape and editing-mode feedback        |     Medium |         Low |
| TERM-WL-014 | Modern text attributes and truecolor          |       High |      Medium |
| TERM-WL-015 | Semantic command transcript                   |       High | Medium-High |
| TERM-WL-016 | Terminal-feature policy model                 |       High |      Medium |

---

# TERM-WL-001: Robust Terminal Parser Foundation

## Intent

Implement a terminal parser capable of safely handling modern VT/xterm-style control streams.

This is the foundation for all other terminal features.

## Problem Statement

A serious SSH client cannot parse terminal output as plain text. SSH channel data is an arbitrary byte stream containing:

* printable UTF-8 text
* C0 and C1 control characters
* ESC sequences
* CSI sequences
* OSC sequences
* DCS/APC/PM sequences
* incomplete sequences spanning multiple network reads
* malformed or malicious sequences

Without a robust parser, features such as OSC 133, OSC 52, mouse handling, hyperlinks, graphics, and synchronized output cannot be implemented safely.

## Functional Requirements

The parser should support at minimum:

* UTF-8 decoding with error handling
* C0 controls
* ESC sequences
* CSI sequences
* OSC sequences
* DCS/APC/PM safe skipping or parsing
* stateful parsing across SSH packet boundaries
* hard limits for control-sequence payloads
* graceful handling of malformed sequences
* event emission for semantic features

## Suggested Parser States

```java
enum ParserState {
    GROUND,
    ESCAPE,
    CSI_ENTRY,
    CSI_PARAM,
    CSI_INTERMEDIATE,
    CSI_IGNORE,
    OSC_STRING,
    OSC_ESC_TERMINATOR,
    DCS_STRING,
    APC_STRING,
    PM_STRING
}
```

## Security Requirements

The parser must enforce configurable limits:

```yaml
terminalParser:
  maxOscBytes: 65536
  maxOsc133Bytes: 4096
  maxOsc52Bytes: 1048576
  maxDcsBytes: 1048576
  malformedSequencePolicy: discard
```

## User Stories

### Story 1: Correctly handle fragmented control sequences

As a terminal user, I want the client to handle escape sequences split across SSH reads correctly.

### Story 2: Ignore unknown sequences safely

As a user, I want unknown terminal sequences to be ignored safely rather than corrupting the screen.

### Story 3: Expose terminal events

As an implementer, I want the parser to emit structured events for OSC 133, OSC 7, OSC 8, OSC 52, mouse, and focus events.

## ADR Topics

* Should the parser be handwritten or based on an existing VT parser?
* How should parser events be represented internally?
* Should unsupported OSC/DCS sequences be logged in debug mode?
* What size limits should apply to OSC/DCS payloads?
* How should malformed UTF-8 be rendered?

## Acceptance Criteria

* Parser handles control sequences split across arbitrary byte chunks.
* Parser supports OSC termination by BEL and ST.
* Parser does not block or allocate unbounded memory on malformed input.
* Unknown sequences do not appear as raw garbage in the terminal screen.
* Parser emits structured events for supported semantic sequences.

---

# TERM-WL-002: OSC 133 Shell Integration

## Intent

Support OSC 133 shell-integration markers for prompt and command lifecycle detection.

OSC 133 allows the remote shell to tell the terminal:

```text
prompt starts here
prompt ends here
command execution begins here
command finished here
```

## Problem Statement

Without shell integration, the client must guess prompt boundaries using fragile heuristics. This breaks for:

* colored prompts
* multi-line prompts
* custom prompt frameworks
* root prompts
* nested shells
* tmux
* remote applications printing prompt-like text

OSC 133 gives the client a semi-structured signal directly from the shell.

## Control Sequences

Supported core markers:

```text
OSC 133;A ST
    prompt start

OSC 133;B ST
    prompt end / command-line input begins

OSC 133;C ST
    command execution begins

OSC 133;D[;exitCode] ST
    command execution finished
```

Where:

```text
OSC = ESC ]
ST  = BEL or ESC \
```

Example byte forms:

```text
\x1b]133;A\x07
\x1b]133;B\x07
\x1b]133;C\x07
\x1b]133;D;0\x07
```

## Functional Requirements

The client should:

* parse OSC 133 markers
* maintain per-session shell state
* record marker positions in scrollback
* associate command output ranges with commands
* record optional exit status
* expose shell state to higher-level features

## Suggested State Machine

```text
UNKNOWN
  on OSC 133;A -> PROMPT_RENDERING

PROMPT_RENDERING
  on OSC 133;B -> PROMPT_IDLE

PROMPT_IDLE
  on local printable input -> COMMAND_EDITING
  on local Enter           -> COMMAND_RUNNING_CANDIDATE
  on OSC 133;C            -> COMMAND_RUNNING

COMMAND_EDITING
  on local Enter           -> COMMAND_RUNNING_CANDIDATE
  on OSC 133;C            -> COMMAND_RUNNING
  on OSC 133;A            -> PROMPT_RENDERING

COMMAND_RUNNING_CANDIDATE
  on OSC 133;C            -> COMMAND_RUNNING
  on output without C      -> COMMAND_RUNNING

COMMAND_RUNNING
  on OSC 133;D            -> COMMAND_FINISHED

COMMAND_FINISHED
  on OSC 133;A            -> PROMPT_RENDERING
```

## Enabled Product Features

OSC 133 enables:

* prompt idle detection
* command duration measurement
* command output selection
* jump to previous/next command
* failed command navigation
* semantic transcript export
* per-pane tmux command state
* safer paste warnings
* root shell idle warnings
* incident timeline generation

## Shell Integration Example: Bash Sketch

```bash
# Command execution begins after command line is accepted.
PS0=$'\033]133;C\007'

__toyssh_prompt_start() {
    local st=$?

    # Previous command finished.
    printf '\033]133;D;%d\007' "$st"

    # New prompt starts.
    printf '\033]133;A\007'
}

PROMPT_COMMAND=__toyssh_prompt_start

# Prompt ends; user input begins.
PS1='\u@\h:\w\$ \[\033]133;B\007\]'
```

Production integration must preserve existing `PROMPT_COMMAND`, `PS0`, and `PS1`.

## User Stories

### Story 1: Detect idle prompt

As a user, I want the client to know when the shell is waiting at a prompt, so that it can warn me after a configurable idle period.

### Story 2: Select last command output

As a developer, I want to copy only the output of the last command without manual mouse selection.

### Story 3: Show failed commands

As an operator, I want to jump between commands that exited with non-zero status.

### Story 4: Track tmux pane state

As a tmux user, I want each tmux pane to show whether it is idle, editing a command, or running a command.

## ADR Topics

* Should shell integration be opt-in or auto-installed?
* How should the client handle partial or broken OSC 133 sequences?
* Should command text be captured from local input, shell markers, or both?
* Should OSC 133 state be trusted or treated as advisory?
* How should nested shells and sudo shells affect state?

## Acceptance Criteria

* Client parses `OSC 133;A/B/C/D`.
* Client records command boundaries in scrollback.
* Client records optional exit status from `OSC 133;D`.
* Client exposes current shell state to the UI.
* Client tolerates missing or out-of-order markers.
* Feature can be disabled per profile.

---

# TERM-WL-003: OSC 7 Current Working Directory Tracking

## Intent

Support OSC 7 to track the remote shell’s current working directory.

## Problem Statement

Terminal emulators often do not know the current directory of the remote shell. This limits integration between terminal, SFTP, file browsing, remote editing, and workspace restore.

OSC 7 lets the shell announce the current directory using a URI.

## Control Sequence

Typical form:

```text
OSC 7 ; file://host/path ST
```

Example:

```text
\x1b]7;file://app-prod-eu-17/etc/nginx\x07
```

## Functional Requirements

The client should:

* parse OSC 7
* extract host and path
* associate current directory with terminal session or tmux pane
* expose cwd to UI components
* update SFTP side panel when configured
* use cwd for new panes/tabs where possible

## Enabled Product Features

* SFTP panel follows shell directory
* “Open current directory in file browser”
* “Upload file to current directory”
* new terminal starts in same directory
* workspace restore remembers last directory
* command transcript includes cwd per command
* file paths in output can be resolved relative to cwd

## Data Model

```yaml
terminalContext:
  host: app-prod-eu-17
  cwd: /etc/nginx
  source: osc7
  updatedAt: 2026-05-29T10:12:44Z
```

## User Stories

### Story 1: SFTP follows terminal cwd

As a user, when I run `cd /etc/nginx`, I want the SFTP panel to follow that directory.

### Story 2: Open file relative to cwd

As a developer, I want clickable relative paths in build output to resolve against the shell’s current directory.

### Story 3: Restore workspace directory

As a user, I want restored sessions to remember their last known working directory.

## ADR Topics

* Should OSC 7 be trusted when host component differs from SSH target?
* How should cwd be represented for nested SSH, containers, and Kubernetes pods?
* Should the SFTP panel follow cwd automatically or only on user request?
* How should invalid or inaccessible paths be handled?

## Acceptance Criteria

* Client parses OSC 7.
* Current directory is visible in session metadata.
* SFTP panel can optionally follow terminal cwd.
* cwd is associated per pane when using native tmux.
* Invalid OSC 7 payloads are ignored safely.

---

# TERM-WL-004: OSC 8 Hyperlinks

## Intent

Support clickable hyperlinks embedded in terminal output.

## Problem Statement

Modern command-line tools frequently emit URLs, file references, ticket IDs, build links, trace IDs, and other navigable references. Plain terminals usually display these as text. OSC 8 allows applications to attach explicit hyperlink targets to visible terminal text.

## Control Sequence

Generic form:

```text
OSC 8 ; params ; URI ST
visible text
OSC 8 ; ; ST
```

Example:

```text
\x1b]8;;https://ci.example.com/job/123\x07CI job #123\x1b]8;;\x07
```

## Functional Requirements

The client should:

* parse OSC 8 hyperlink start/end
* associate hyperlink URI with terminal cell ranges
* show hyperlink affordance on hover
* support click actions
* apply security policy before opening
* support copying hyperlink target
* preserve hyperlinks in transcript export where feasible

## Supported Link Types

Initial support:

* `https://`
* `http://`
* `file://` with policy
* custom application schemes, configurable
* ticket/incident system URLs
* observability URLs
* CI/CD URLs

## Security Requirements

The client must:

* never auto-open links
* display the target before opening
* distinguish visible text from actual URI
* optionally block unsafe schemes
* optionally require confirmation for links from production hosts
* support copy-target without opening

## Enabled Product Features

* build output links to CI job
* test output links to source files
* incident IDs link to ticket system
* trace IDs link to observability platform
* compiler output links to local/remote editor
* remote file paths link to SFTP/open-file action

## User Stories

### Story 1: Open CI link from terminal

As a developer, I want to click a CI job link printed in terminal output.

### Story 2: Inspect link before opening

As a security-conscious user, I want to see the actual URI before opening a hyperlink emitted by a remote host.

### Story 3: Use custom incident links

As an operator, I want incident IDs printed by scripts to become clickable links to the incident system.

## ADR Topics

* Which URI schemes should be allowed by default?
* Should hyperlink opening be delegated to system browser?
* Should terminal hyperlinks be preserved in transcript export?
* How should file links interact with SFTP and local editors?
* Should hyperlink policies vary by host trust level?

## Acceptance Criteria

* Client renders OSC 8 hyperlinks as clickable regions.
* Client can copy hyperlink target.
* Client requires confirmation according to policy.
* Client does not auto-open remote-provided links.
* Malformed hyperlinks are ignored safely.

---

# TERM-WL-005: OSC 52 Clipboard Integration with Permissions

## Intent

Support remote-to-local clipboard integration using OSC 52, guarded by an explicit permission model.

## Problem Statement

Remote terminal applications such as vim, neovim, tmux, shell scripts, and CLI tools often need to copy text to the local clipboard. Without OSC 52, users resort to mouse selection, terminal scrollback selection, or manual copy.

However, clipboard access is security-sensitive. A remote host must not be allowed to silently read or overwrite sensitive clipboard content unless explicitly trusted.

## Control Sequence

Typical write form:

```text
OSC 52 ; clipboard ; base64-data ST
```

Example conceptually:

```text
\x1b]52;c;SGVsbG8=\x07
```

## Functional Requirements

The client should support:

* OSC 52 clipboard write requests
* optional OSC 52 clipboard read/query handling
* per-host clipboard permissions
* preview before write
* maximum clipboard payload size
* audit event for clipboard writes
* user-visible notification

## Permission Model

Recommended defaults:

```yaml
clipboardPolicy:
  unknownHosts:
    write: ask
    read: deny
  trustedDevHosts:
    write: allow
    read: ask
  productionHosts:
    write: ask
    read: deny
```

## Clipboard Request UI

```text
Remote application wants to copy 184 bytes to your clipboard.

Host: prod-bastion
Preview:
    kubectl logs -n billing ...

Options:
    [Allow once]
    [Always allow for this host]
    [Deny]
```

## Security Requirements

The client should:

* deny clipboard read/query by default
* ask or deny clipboard writes from untrusted hosts
* limit payload size
* preview text content where possible
* show binary/large content warning
* log clipboard events in session transcript metadata
* allow per-profile override

## Enabled Product Features

* copy from remote vim/neovim
* copy from tmux buffers
* copy command output without mouse selection
* copy generated tokens or commands deliberately
* integrate remote CLI tools with local clipboard

## User Stories

### Story 1: Copy from remote editor

As a developer, I want yanked text in remote vim to appear in my local clipboard.

### Story 2: Protect clipboard in production

As an operator, I do not want production servers to silently overwrite my clipboard.

### Story 3: Deny clipboard reads

As a security-conscious user, I want remote clipboard read attempts blocked by default.

## ADR Topics

* Should OSC 52 write be enabled by default?
* Should OSC 52 read/query be supported at all?
* How should clipboard permissions be stored?
* What payload size limits should be used?
* How should binary clipboard content be handled?

## Acceptance Criteria

* Client parses OSC 52 write requests.
* Client applies permission policy before changing local clipboard.
* Client denies read/query by default.
* User can configure policy per profile or trust group.
* Clipboard operations are visible to the user.

---

# TERM-WL-006: Bracketed Paste and Paste Inspection

## Intent

Support bracketed paste mode and augment it with client-side paste inspection.

## Problem Statement

Pasting multi-line commands into a terminal is a common source of accidents. Dangerous cases include:

* pasted command executes immediately because of trailing newline
* hidden control characters
* misleading Unicode characters
* production/root shell target
* destructive commands in copied scripts
* pasted rich-text content with unexpected formatting
* `curl | sh`
* `rm -rf`
* `kubectl delete`
* `terraform destroy`
* SQL mutations

Bracketed paste helps remote applications distinguish pasted text from typed text. Client-side paste inspection can further reduce risk.

## Control Sequences

When bracketed paste mode is enabled by the remote application, pasted text is sent as:

```text
ESC [ 200 ~
pasted content
ESC [ 201 ~
```

## Functional Requirements

The client should:

* support remote enabling/disabling of bracketed paste mode
* wrap paste payloads in bracketed-paste delimiters when enabled
* inspect paste content before sending
* warn on risky content
* show paste preview
* support “paste line by line”
* support “paste without trailing newline”
* support “open paste in review editor”
* apply stricter rules for production/root sessions

## Risk Indicators

Initial detectors:

```text
multi-line paste
trailing newline
control characters
hidden Unicode / bidi controls
rm -rf
dd if=
mkfs
systemctl restart/stop
reboot/shutdown
iptables/nft changes
kubectl delete/drain/scale
helm upgrade --install in prod
terraform apply/destroy
ansible-playbook against prod inventory
psql ALTER/DROP/TRUNCATE/DELETE without WHERE
curl | sh
wget | bash
base64 -d | sh
sudo in production
```

## Example Warning

```text
You are about to paste 23 lines into:

    prod-eu / pg-prod-eu-primary / ROOT SHELL

Risk indicators:
    - multi-line paste
    - contains systemctl restart postgresql
    - contains SQL ALTER SYSTEM
    - trailing newline present

Options:
    [Open in review editor]
    [Paste line by line]
    [Paste without final newline]
    [Paste anyway]
    [Cancel]
```

## User Stories

### Story 1: Avoid accidental execution

As a user, I want the client to warn me before pasting text with a trailing newline into a shell.

### Story 2: Production paste guardrail

As an operator, I want stricter paste confirmation in production sessions.

### Story 3: Preserve bracketed paste semantics

As a terminal application user, I want vim, bash, zsh, and other programs to receive bracketed-paste delimiters when they request them.

## ADR Topics

* Should paste inspection be enabled by default?
* What risk rules should be built in?
* Should users be able to define custom paste-risk rules?
* How should the client distinguish shell prompt from full-screen applications?
* How should paste inspection interact with bracketed paste mode?
* Should paste policies be profile/environment dependent?

## Acceptance Criteria

* Client supports bracketed paste mode.
* Client inspects pasted text before sending.
* Client warns on multi-line and trailing-newline paste according to policy.
* Client can paste line-by-line.
* Client can strip final newline.
* Client never modifies pasted text silently.

---

# TERM-WL-007: Focus In/Out Events

## Intent

Support terminal focus events so remote applications can react when the terminal gains or loses focus.

## Problem Statement

Modern terminal applications may want to refresh, autosave, update status, pause activity, or change UI state when the terminal gains or loses focus.

Without focus reporting, the application cannot distinguish active and inactive terminal focus.

## Control Sequences

When focus reporting is enabled by the application, the terminal sends:

```text
focus in:  ESC [ I
focus out: ESC [ O
```

## Functional Requirements

The client should:

* support application enabling/disabling of focus reporting
* send focus-in when terminal component gains focus
* send focus-out when terminal component loses focus
* support per-pane focus events in native tmux mode
* avoid sending focus events unless requested

## Enabled Product Features

* remote vim/neovim can respond to focus changes
* TUIs can pause/resume activity
* shells can update prompt state on focus return
* client can coordinate idle detection with actual focus

## User Stories

### Story 1: Notify remote editor of focus change

As a user, I want remote vim to know when the terminal window regains focus.

### Story 2: Avoid unsolicited sequences

As a user, I do not want focus events sent to simple shells unless the remote application requested them.

## ADR Topics

* Should focus tracking be global or per terminal component?
* How should focus be handled in native tmux pane grids?
* Should focus events be suppressed when the application is not in alternate screen?
* Should focus events be visible in debug logs?

## Acceptance Criteria

* Client honors focus-reporting mode.
* Client sends focus-in/out only when enabled.
* Focus events are routed to the correct terminal channel or pane.
* Feature can be disabled per profile.

---

# TERM-WL-008: Mouse Reporting Modes

## Intent

Support modern terminal mouse reporting so TUIs, editors, and tmux can receive mouse input.

## Problem Statement

Many terminal applications depend on mouse reporting:

* vim/neovim
* tmux
* less
* htop
* mc
* text UI frameworks
* dashboards
* terminal file managers

Without mouse support, these applications feel broken or degraded.

## Functional Requirements

The client should support at least:

* X10 mouse compatibility mode
* normal tracking
* button-event tracking
* any-event tracking
* SGR mouse mode
* wheel events
* modifier keys
* mouse reporting in alternate screen
* configurable local selection override

## Input Routing Requirements

Mouse events may be consumed by different layers:

```text
local GUI:
    pane resize
    tab selection
    scrollback selection

remote terminal application:
    vim mouse mode
    tmux mouse mode
    htop click

native tmux mode:
    GUI pane manager
    application inside selected pane
```

The client must clearly decide whether a mouse gesture is local or remote.

## User Stories

### Story 1: Use mouse in tmux

As a tmux user, I want mouse pane selection, resizing, and scrolling to work properly.

### Story 2: Use mouse in vim

As a developer, I want remote vim mouse selection and cursor positioning to work.

### Story 3: Select terminal text locally

As a user, I want a modifier key to force local text selection even when remote mouse mode is active.

## ADR Topics

* Which mouse protocols should be implemented first?
* How should local selection override be configured?
* How should mouse events be routed in native tmux mode?
* Should the client support pixel-precision mouse protocols later?
* How should scroll wheel events interact with alternate screen and scrollback?

## Acceptance Criteria

* Client supports SGR mouse mode.
* Client sends wheel events to remote applications when mouse mode is active.
* User can force local text selection.
* Mouse support works in alternate screen applications.
* Feature can be disabled per profile.

---

# TERM-WL-009: Enhanced Keyboard Reporting

## Intent

Support more precise keyboard reporting than legacy terminal encodings provide.

## Problem Statement

Traditional terminal keyboard input is ambiguous.

Examples:

```text
Ctrl-I versus Tab
Ctrl-M versus Enter
Escape versus Alt-prefix
Ctrl-[ versus Escape
some Ctrl+Shift combinations
function keys with modifiers
key press versus key repeat versus key release
```

Modern terminal protocols such as kitty keyboard protocol and CSI-u-style extensions address these limitations.

## Functional Requirements

Initial implementation should support strong xterm-compatible behavior:

* application cursor mode
* application keypad mode
* function keys
* Alt/meta combinations
* modified arrow keys
* modified function keys

Later implementation may support:

* CSI-u-compatible extended keys
* kitty keyboard protocol
* key press/repeat/release events
* better Ctrl/Alt/Shift/Super distinction
* better Unicode key handling

## Suggested Implementation Phases

### Phase 1: Baseline xterm-compatible keyboard

```text
ordinary text input
Enter, Tab, Backspace, Escape
arrow keys
function keys
Alt/meta prefix
application cursor mode
application keypad mode
modified arrows/function keys
```

### Phase 2: Extended keyboard compatibility

```text
CSI-u style sequences where appropriate
better Ctrl+Shift handling
improved modifier reporting
```

### Phase 3: Kitty keyboard protocol

```text
application opt-in
mode stack support
key press/repeat/release
richer modifier representation
```

## User Stories

### Story 1: Modern editor compatibility

As a developer, I want terminal editors to distinguish complex key combinations where supported.

### Story 2: Avoid breaking legacy applications

As a user, I want enhanced keyboard reporting to be opt-in and not break older terminal applications.

## ADR Topics

* Which keyboard protocol should be supported first?
* How should Java/Swing key events map to terminal key events?
* How should IME input be handled?
* Should key release/repeat events be supported?
* How should enhanced keyboard mode interact with tmux?

## Acceptance Criteria

* Baseline xterm-compatible keyboard behavior works reliably.
* Enhanced keyboard modes are not enabled unless requested.
* Application cursor/keypad modes are honored.
* Modified arrow/function keys are encoded correctly.
* Keyboard protocol state is per terminal or per tmux pane.

---

# TERM-WL-010: Synchronized Output / Synchronized Updates

## Intent

Support terminal synchronized output mode to reduce flicker and visual tearing during full-screen redraws.

## Problem Statement

Many terminal applications redraw the screen using many small updates. Without synchronization, the user may see intermediate states, flicker, or tearing.

A terminal emulator can also waste CPU repainting too frequently.

Synchronized output allows applications to request that the terminal defer visible rendering until a coherent update is complete.

## Functional Requirements

The client should:

* recognize synchronized output enable/disable sequences
* continue updating internal terminal state while synchronized mode is active
* defer painting until synchronization ends
* enforce timeout/failsafe if synchronization is never disabled
* integrate with Swing repaint coalescing

## Rendering Behavior

```text
sync mode disabled:
    apply terminal updates
    schedule repaint normally

sync mode enabled:
    apply terminal updates internally
    mark dirty regions
    do not repaint immediately

sync mode disabled again:
    repaint dirty regions once
```

## User Stories

### Story 1: Reduce flicker in TUIs

As a user, I want full-screen terminal applications to redraw cleanly.

### Story 2: Avoid stuck invisible updates

As a user, I want the terminal to recover if an application enables synchronized output and crashes.

## ADR Topics

* Which synchronized-output protocol variant should be supported?
* What maximum synchronization duration should be allowed?
* Should synchronization be ignored when output volume is low?
* How should this interact with the Swing EDT and repaint batching?

## Acceptance Criteria

* Client can defer repaint during synchronized output.
* Client applies terminal state updates while deferred.
* Client repaints once synchronization ends.
* Client has timeout protection.
* Feature can be disabled for debugging.

---

# TERM-WL-011: Inline Graphics Support

## Intent

Support inline graphics protocols for displaying images or graphical artifacts inside terminal output.

## Problem Statement

Developers and operators increasingly use terminal workflows that produce images:

* plots
* charts
* diagrams
* QR codes
* test screenshots
* generated reports
* architecture sketches
* rendered logs

Without inline graphics, the user must download files separately or open external viewers.

## Candidate Protocols

Potential support targets:

* Sixel
* kitty graphics protocol
* iTerm2 inline image / file protocol

## Recommended Implementation Order

```text
1. Sixel
2. kitty graphics protocol
3. iTerm2 inline image compatibility
```

Alternatively, postpone all graphics support until core terminal behavior is mature.

## Security and Resource Requirements

The client must enforce:

* maximum image dimensions
* maximum image byte size
* maximum total graphics memory
* scrollback eviction cleanup
* no automatic local file writes
* no automatic external opening
* safe decoding failure behavior

## Enabled Product Features

* view generated charts
* display QR codes
* view remote test screenshots
* visualize diagnostic graphs
* show inline architecture diagrams
* preview small image artifacts

## User Stories

### Story 1: View remote plot inline

As a developer, I want a remote Python script to display a generated plot directly in the terminal.

### Story 2: Avoid resource exhaustion

As a user, I want large or malicious image payloads to be rejected safely.

## ADR Topics

* Should inline graphics be supported in initial release?
* Which protocol should be implemented first?
* Should images persist in scrollback?
* How should image memory be accounted?
* Should inline images be exportable in transcripts?

## Acceptance Criteria

* Unsupported graphics sequences are ignored safely.
* If implemented, graphics payloads are size-limited.
* Image rendering does not block the UI thread.
* Images are removed from memory when scrollback is evicted.
* Feature can be disabled per profile.

---

# TERM-WL-012: Terminal Capability Queries and Reporting

## Intent

Provide accurate terminal capability reporting to remote applications.

## Problem Statement

Remote applications often rely on `$TERM`, but `$TERM` is frequently too coarse:

```text
xterm
xterm-256color
screen
screen-256color
tmux-256color
```

It does not reliably communicate support for:

* OSC 52
* OSC 8
* OSC 133
* truecolor
* synchronized output
* enhanced keyboard protocols
* graphics protocols
* focus events
* bracketed paste
* mouse modes

A modern terminal should expose capabilities more precisely where possible.

## Functional Requirements

The client should maintain an internal capability model:

```yaml
terminalCapabilities:
  truecolor: true
  bracketedPaste: true
  focusEvents: true
  mouseSgr: true
  osc7Cwd: true
  osc8Hyperlinks: true
  osc52ClipboardWrite: ask
  osc52ClipboardRead: deny
  osc133ShellIntegration: true
  synchronizedOutput: true
  sixel: false
  kittyGraphics: false
  kittyKeyboard: false
```

The client should:

* set appropriate environment variables where possible
* respond accurately to supported terminal capability queries
* expose feature state in debug/about panel
* avoid claiming unsupported features
* account for tmux/screen intermediate layers

## User Stories

### Story 1: Remote app detects terminal features

As a developer, I want remote applications to detect that hyperlinks and truecolor are supported.

### Story 2: Debug terminal compatibility

As a user, I want to see which terminal capabilities the client claims to support.

## ADR Topics

* Which capability-query protocols should be supported?
* What should `$TERM` be set to?
* Should the client define a custom terminal name?
* Should `COLORTERM=truecolor` be set?
* Should feature reporting be disabled for compatibility?

## Acceptance Criteria

* Client maintains explicit capability registry.
* Client does not advertise unsupported capabilities.
* Capability state is visible for debugging.
* Environment variables can be configured per profile.
* Feature reporting can be disabled.

---

# TERM-WL-013: Cursor Shape and Editing-Mode Feedback

## Intent

Support cursor-shape changes requested by shells and editors.

## Problem Statement

Many users rely on cursor shape to distinguish editing modes:

```text
block cursor: normal mode
bar cursor: insert mode
underline cursor: replace mode
```

This is useful in:

* vim/neovim
* readline vi mode
* zsh vi mode
* fish
* shell prompt frameworks
* terminal editors

## Functional Requirements

The client should support:

* block cursor
* bar cursor
* underline cursor
* blinking/non-blinking variants, if feasible
* per-terminal or per-pane cursor state
* cursor reset on terminal reset

## Enabled Product Features

* immediate visual editing-mode feedback
* better vim/neovim compatibility
* better shell vi-mode compatibility
* visual polish

## User Stories

### Story 1: Vim cursor shape

As a vim user, I want the cursor to change shape between normal and insert modes.

### Story 2: Shell vi mode

As a shell user, I want my prompt to show insert/normal mode through cursor shape.

## ADR Topics

* Which cursor-shape control sequences should be supported?
* Should blinking be honored or controlled by local preference?
* How should cursor shape interact with focus and inactive panes?
* Should cursor shape reset on alternate-screen exit?

## Acceptance Criteria

* Client supports block, bar, and underline cursor shapes.
* Cursor shape is maintained per terminal pane.
* Cursor shape resets correctly.
* Local user preference can override blinking.

---

# TERM-WL-014: Modern Text Attributes and Truecolor

## Intent

Support modern text styling expected by contemporary CLI tools.

## Problem Statement

Modern terminal applications assume more than 16 colors and bold text. They often use:

* 256-color palette
* 24-bit RGB truecolor
* italic
* faint
* underline
* styled underline
* strikethrough
* reverse video
* conceal
* hyperlink spans

Without these attributes, output from modern tools appears degraded or misleading.

## Functional Requirements

The terminal renderer should support:

* 16-color palette
* 256-color palette
* 24-bit foreground/background color
* bold
* faint
* italic
* underline
* double underline, if feasible
* curly/dotted/dashed underline, if feasible
* strikethrough
* reverse
* conceal
* reset behavior
* configurable color theme

## User Stories

### Story 1: Render modern CLI output

As a developer, I want tools such as diff viewers, test runners, and log viewers to render as intended.

### Story 2: Use truecolor themes

As a user, I want terminal applications with truecolor themes to display correctly.

## ADR Topics

* How should text attributes be represented in terminal cells?
* How should font fallback handle italic/bold?
* Should styled underline be implemented initially?
* How should color themes interact with ANSI colors?
* Should truecolor be advertised by default?

## Acceptance Criteria

* Client supports 256-color and truecolor.
* Basic SGR attributes render correctly.
* Attribute reset behavior is correct.
* Renderer supports theme configuration.
* Terminal capability model reflects truecolor support.

---

# TERM-WL-015: Semantic Command Transcript

## Intent

Use terminal semantic events to build structured command transcripts.

## Problem Statement

Traditional terminal logs are raw byte or text streams. They are difficult to search, summarize, audit, or attach to incident reports.

With OSC 133, OSC 7, local input tracking, and exit status markers, the client can construct a structured transcript.

## Transcript Model

Example:

```json
{
  "host": "app-prod-eu-17",
  "cwd": "/srv/billing",
  "command": "systemctl status billing-api",
  "startedAt": "2026-05-29T10:12:01Z",
  "finishedAt": "2026-05-29T10:12:02Z",
  "exitCode": 3,
  "outputRange": {
    "start": 12340,
    "end": 12420
  }
}
```

## Functional Requirements

The client should record:

* command text, where available
* command start timestamp
* command finish timestamp
* exit status
* cwd
* host/session/pane identity
* stdout/stderr distinction, where available
* output scrollback range
* paste events
* clipboard events
* privilege context
* tunnel/probe events nearby

## Enabled Product Features

* jump to previous/next command
* show failed commands
* export incident timeline
* copy command output
* summarize session
* search commands by exit status
* correlate commands with host snapshots
* attach command output to tickets

## User Stories

### Story 1: Export command history with output

As an operator, I want to export commands and outputs from an incident session.

### Story 2: Find failed commands

As a developer, I want to quickly find commands that failed.

### Story 3: Copy last command output

As a user, I want to copy only the output of the last command.

## ADR Topics

* How should command text be captured?
* Should transcripts store raw bytes, rendered text, or both?
* How should sensitive output be redacted?
* How long should transcripts be retained?
* How should transcripts behave with nested shells and tmux panes?
* How should transcript export represent terminal colors/hyperlinks?

## Acceptance Criteria

* Client can segment command output using OSC 133 markers.
* Client records command duration and exit status where available.
* Client can copy the last command output.
* Client can list failed commands.
* Transcript storage can be disabled.
* Sensitive transcript retention is configurable.

---

# TERM-WL-016: Terminal Feature Policy Model

## Intent

Provide a central policy model controlling terminal features that affect safety, privacy, or trust.

## Problem Statement

Some terminal features are powerful but potentially dangerous:

* OSC 52 clipboard access
* OSC 8 hyperlinks
* inline graphics
* file transfer sequences
* paste behavior
* local file links
* capability reporting
* terminal title manipulation
* shell integration trust

These should not be implemented as unconditional behaviors.

## Policy Model Example

```yaml
terminalPolicy:
  hyperlinks:
    open:
      unknownHosts: confirm
      trustedDevHosts: allow
      productionHosts: confirm
    allowedSchemes:
      - https
      - http
      - file

  clipboard:
    write:
      unknownHosts: ask
      trustedDevHosts: allow
      productionHosts: ask
    read:
      default: deny

  paste:
    inspect: true
    confirmMultilineInProduction: true
    confirmTrailingNewline: true
    blockBidiControls: true

  graphics:
    enabled: false
    maxImageBytes: 1048576

  shellIntegration:
    osc133:
      enabled: true
      trustLevel: advisory
```

## Functional Requirements

The policy model should control:

* clipboard writes
* clipboard reads
* hyperlink opening
* inline graphics
* paste inspection
* terminal file transfer sequences
* shell integration trust level
* sequence logging
* terminal capability advertisement

## User Stories

### Story 1: Different policy for production

As an operator, I want stricter terminal-feature permissions for production servers.

### Story 2: Trust development hosts

As a developer, I want trusted dev boxes to use clipboard integration without repeated prompts.

### Story 3: Disable risky features globally

As a security-conscious user, I want to disable remote clipboard and inline graphics entirely.

## ADR Topics

* Should policies be per profile, per workspace, per host group, or global?
* How should trust groups be defined?
* Should policy decisions be logged?
* How should temporary “allow once” decisions be represented?
* How should enterprise-managed policy override user preferences?

## Acceptance Criteria

* Terminal features consult a central policy service.
* Policy can vary by host/profile/environment.
* User can allow/deny clipboard writes per request.
* Risky features can be disabled globally.
* Policy decisions can be logged.

---

# 4. Suggested Implementation Roadmap

## Phase 1: Terminal Core

Implement:

* TERM-WL-001: robust terminal parser foundation
* TERM-WL-014: modern attributes and truecolor
* baseline keyboard and mouse support
* alternate screen
* scrollback
* safe unknown-sequence handling

## Phase 2: Safety-Critical Interaction

Implement:

* TERM-WL-006: bracketed paste and paste inspection
* TERM-WL-016: terminal feature policy model
* basic OSC 52 write with ask/deny/allow policy
* basic OSC 8 hyperlink parsing with confirmation

## Phase 3: Shell Semantics

Implement:

* TERM-WL-002: OSC 133 shell integration
* TERM-WL-003: OSC 7 current working directory tracking
* TERM-WL-015: semantic command transcript
* prompt idle detection
* command output selection

## Phase 4: TUI Compatibility and Polish

Implement:

* TERM-WL-007: focus events
* TERM-WL-008: expanded mouse reporting
* TERM-WL-013: cursor shape
* TERM-WL-010: synchronized output

## Phase 5: Advanced Capability Negotiation and Graphics

Implement:

* TERM-WL-012: terminal capability queries and reporting
* TERM-WL-009: enhanced keyboard reporting
* TERM-WL-011: inline graphics, if justified

---

# 5. Initial ADR Backlog

Suggested ADRs:

1. ADR: Terminal parser architecture and supported control-sequence families
2. ADR: Terminal semantic event model
3. ADR: OSC 133 shell integration support
4. ADR: Current working directory tracking using OSC 7
5. ADR: Hyperlink support and URI safety policy
6. ADR: Clipboard integration and OSC 52 permission model
7. ADR: Bracketed paste and paste-risk inspection
8. ADR: Mouse and keyboard protocol compatibility strategy
9. ADR: Terminal capability reporting strategy
10. ADR: Semantic command transcript storage and retention
11. ADR: Terminal feature policy model
12. ADR: Inline graphics support decision
13. ADR: Terminal rendering and repaint batching strategy
14. ADR: Native tmux integration interaction with terminal semantics

---

# 6. Initial Implementation Epics

## Epic A: Terminal Parser and Renderer Foundation

Scope:

* VT parser
* CSI/OSC parsing
* terminal grid
* scrollback
* attributes
* truecolor
* alternate screen
* parser limits

Enables:

* all other terminal features

## Epic B: Safe Paste and Clipboard

Scope:

* bracketed paste
* paste inspector
* paste warning UI
* OSC 52 write support
* clipboard policy
* audit events

Enables:

* DevOps safety workflows
* production paste guardrails
* remote editor clipboard support

## Epic C: Shell Integration

Scope:

* OSC 133 parsing
* shell state model
* command marker recording
* OSC 7 cwd tracking
* bash/zsh/fish integration snippets

Enables:

* prompt idle detection
* semantic transcript
* SFTP follows cwd
* command output selection

## Epic D: Semantic Transcript

Scope:

* command range model
* command duration
* exit status
* cwd association
* transcript export
* failed command navigation

Depends on:

* shell integration
* terminal scrollback model

## Epic E: Hyperlinks and Feature Policy

Scope:

* OSC 8 hyperlinks
* link hover/click UI
* URI safety policy
* terminal feature policy model
* trust groups

Enables:

* clickable CI/build/ticket links
* safe opening of remote-provided links

## Epic F: TUI Compatibility

Scope:

* mouse reporting modes
* focus events
* cursor shape
* synchronized output
* enhanced keyboard investigation

Enables:

* better vim/tmux/less/htop compatibility
* smoother full-screen TUIs

## Epic G: Advanced Media and Capability Reporting

Scope:

* capability registry
* terminal feature reporting
* Sixel/graphics feasibility
* advanced keyboard protocols

Depends on:

* mature terminal parser and renderer

---

# 7. Non-Goals for Initial Implementation

The first implementation should not attempt:

* complete VT340/DEC terminal historical compatibility
* perfect support for every obscure private mode
* unconditional remote clipboard access
* unconditional inline graphics
* automatic browser opening from remote links
* fully trusted shell integration
* perfect command capture without shell cooperation
* perfect privilege detection
* full tmux replacement before terminal core is stable
* terminal AI automation that runs commands without user review

---

# 8. Recommended Priority Summary

## Must-Have

```text
robust parser
UTF-8
SGR attributes
256-color and truecolor
alternate screen
scrollback
basic keyboard
window resize
bracketed paste
safe unknown OSC handling
```

## High-Value Differentiators

```text
OSC 133 shell integration
OSC 7 current directory
OSC 8 hyperlinks
OSC 52 clipboard with policy
paste inspection
semantic command transcript
prompt idle detection
SFTP follows cwd
```

## Advanced Polish

```text
focus events
SGR mouse
cursor shape
synchronized output
enhanced keyboard protocols
terminal capability reporting
inline graphics
```

## Product-Level Outcomes

```text
safe production paste
root shell idle warning
failed command navigation
copy last command output
incident transcript export
native tmux pane state
remote file navigation from terminal paths
developer-friendly terminal hyperlinks
```

---

# 9. Summary

The most important strategic feature is OSC 133 shell integration. It turns an unstructured terminal byte stream into a semi-structured command/session timeline.

The most important safety feature is bracketed paste plus client-side paste inspection.

The most important integration feature is OSC 7 current-directory tracking, because it connects terminal state with SFTP, file browsing, remote editing, and workspace restore.

The most security-sensitive feature is OSC 52 clipboard integration and therefore requires a permission model.

The most developer-visible polish features are OSC 8 hyperlinks, truecolor, cursor shape, mouse support, and synchronized output.

The client should evolve from:

```text
terminal emulator that paints characters
```

toward:

```text
semantic remote workbench that understands terminal events, shell state,
command boundaries, user intent, and operational risk
```
