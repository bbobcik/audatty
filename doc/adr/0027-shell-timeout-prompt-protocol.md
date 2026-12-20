# ADR 0027 Shell timeout prompt protocol

## Status

Accepted for direct shells and optional tmux timeout protection.

## Context

Bash can log out an idle shell when the primary prompt is waiting and `TMOUT` expires.
SSH keepalive has a different purpose and cannot report when that deadline approaches.
Several Bash shells in one tmux window can have independent deadlines.

## Decision

The current Bash snippet sends private OSC 8247 version 2 reports.
The terminal parser emits a bounded, typed event and the app owns one timeout tracker per connection attempt.
This event stays in the desktop session coordinator.
Direct reports use `-;-` as the server and pane, and tmux reports use the server process ID and `$TMUX_PANE`.
The attached tmux client receives those reports through tmux passthrough when enabled.

The OSC body uses the following fields, terminated with BEL or ST.

```text
8247;audatty-timeout;2;prompt;server;pane;shell;serial;timeout;hold|-
8247;audatty-timeout;2;leave|ready|rejected;server;pane;shell;serial
8247;audatty-timeout;2;started;server;pane;shell;serial;hold-seconds
```

A shell generates its own lifetime ID and increments the serial at every primary prompt.
The timeout tracker anchors a deadline to the first report for a prompt.
A duplicate report cannot restart a deadline or clear an acknowledgement.
`-` represents an unknown timeout and `0` represents a disabled timeout.
A fixed estimate still requires a prompt report.
An automatic hold needs both a positive deadline and a compatible hold action.
Report missing deadline and incompatible snippet independently so repairing one does not hide the other.
A manual direct request suppresses automatic dispatch at that prompt only.
Only automatic attempts consume the unattended allowance across prompts until keyboard activity.

OSC is advisory.
A direct hold requires a current hold-capable prompt and either a manual request or the corresponding automatic policy.
The client snapshots the configured duration and action for the request.
It sends the fixed probe first, then after a matching ready report it sends the ASCII duration and action separated by a colon.
Each hexadecimal nibble of those bytes is a private Readline key `ESC [ (9900 + nibble) ~` and the dispatch key ends the frame.
The shell collects the bounded frame only while a prompt permit is active.
It validates a positive signed 64-bit decimal duration and either the built-in action or a named function present in that shell.
The client also supports installed version 1 snippets when their pinned settings equal the client policy.
The snippet checks that Bash is at the same primary Readline prompt both times and that the draft has stayed the same since the probe.
The built-in hold in a direct Bash session saves the draft and cursor locally in Bash and restores them at the next primary prompt.
The restoration binding edits the line buffer, so the draft requires its own Enter to run.
Custom hold functions and tmux holds require an empty prompt.
Only a successful check sets the input to invoke the bundled hold function and enables the macro's private accept key.
A rejected check leaves typed input in place.
The client guards terminal input for at most two seconds and releases the guard after confirmation, rejection, or connection loss.
The default hold uses finite Bash `read -t` intervals and continues until Enter or until their total reaches the requested duration.
The reviewed named-function variant receives the full duration in seconds.

## Consequences

Per-pane countdowns show observed prompt reports while attached to tmux.
An optional per-account helper links the tmux client process and PTY to its SSH connection.
The app sends typed requests over no-PTY channels on the same verified SSH transport.
The helper checks the real tmux client, server, pane and prompt before it acts.
For version 2 it includes the request's duration and action in the private pane permit and stores both with a detached lease.
For version 1 it verifies the requested parameters against the pinned values in the prompt report.
The attached handshake uses a one-time server permit that expires within 500 milliseconds, and AudaTTY accepts readiness only during the first second of its input guard.
The detached worker holds at most one lease per pane and prompt and needs the tmux server to have zero attached clients when it probes and dispatches.
The worker checks the lease again immediately before dispatch.
Explicit cancellation acquires the same final dispatch lock and acknowledges that it has removed the pending leases.
The remaining native tmux roadmap in ADR 0018 stays outside this protocol.
