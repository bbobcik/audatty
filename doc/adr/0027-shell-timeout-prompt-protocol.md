# ADR 0027 Shell timeout prompt protocol

## Status

Accepted for direct shells and tmux countdowns.

## Context

Bash can log out an idle shell when the primary prompt is waiting and `TMOUT` expires.
SSH keepalive has a different purpose and cannot report when that deadline approaches.
Several Bash shells in one tmux window can have independent deadlines.

## Decision

The installed Bash snippet sends private OSC 8247 version 1 reports.
The terminal parser emits a bounded, typed event and the app owns one timeout tracker per connection attempt.
This event stays in the desktop session coordinator.
Direct reports use `-;-` as the server and pane, and tmux reports use the server process ID and `$TMUX_PANE`.
The attached tmux client receives those reports through tmux passthrough when enabled.

The OSC body uses the following fields, terminated with BEL or ST.

```text
8247;audatty-timeout;1;prompt;server;pane;shell;serial;timeout;hold-seconds;hold-function
8247;audatty-timeout;1;leave|ready|rejected|started;server;pane;shell;serial
```

A shell generates its own lifetime ID and increments the serial at every primary prompt.
The timeout tracker anchors a deadline to the first report for a prompt.
A duplicate report cannot restart a deadline or clear an acknowledgement.
`-` represents an unknown timeout and `0` represents a disabled timeout.
A fixed estimate still requires a prompt report.

OSC is advisory.
A direct hold requires a current prompt with the exact locally configured function and duration, and either a manual request or the corresponding automatic policy.
The client sends fixed probe and dispatch keys, and only dispatches after a matching ready report.
The snippet checks that Bash is at the same empty primary Readline prompt both times.
Only a successful check sets the input to invoke the bundled hold function and enables the macro's private accept key.
A rejected check leaves typed input in place.
The client guards terminal input for at most two seconds and releases the guard after confirmation, rejection, or connection loss.
The default hold uses a finite Bash `read -t` and the reviewed named-function variant passes that duration in seconds to the installed function.

## Consequences

Per-pane countdowns show observed prompt reports while attached to tmux.
Tmux input targeting and detached protection require owner and pane verification over a separate channel.
The remaining native tmux roadmap in ADR 0018 stays outside this protocol.
