# Terminal-mediated desktop sudo

## Intent

An operator running ordinary sudo in a directly connected Audatty SSH session can review a desktop prompt and send a one-off value or an existing sensitive sequence with minimal interaction.
Replace the current terminal-only sudo askpass snippet with this behavior.

## Agreed behavior

- An installed shell snippet requests desktop sudo through invisible terminal control sequences.
- The desktop dialog opens for a request and offers a masked input field and the session's effective sensitive sequences.
- Show the verified SSH destination separately from the server-reported current host, current user, and command line when available.
- Look up the last-used sequence by the server-reported `user@current-host`, independently of the session name and its effective sequence list.
- Remember the selected sequence identity, not the secret; persistence across application restarts is a proposed builder choice.
- Preselect a remembered sequence only if it remains available in the current session.
- Enter confirms the selected or entered value; opening the dialog alone never sends it.
- Block keyboard and mouse input to the originating terminal session from the start of the challenge until the credentials dialog ends or `snippet finished` arrives, whichever happens first.
- A locked vault must still be unlocked before a saved value can be sent.
- Support directly connected SSH accounts; switched-user and nested-SSH desktop sudo are outside this scope.
- When the desktop facility is unavailable before a request starts, use ordinary terminal sudo.
- An active request that expires, is cancelled, or fails must not silently retry through the terminal.

## Approach

The chosen approach uses a bounded terminal control sequence for the request and the same SSH terminal for the response.
The existing second-channel desktop sudo companion was considered, including a hybrid terminal request with a separate response channel, but was not selected.
The terminal protocol must preserve the existing module boundaries and sensitive-input handling.

When sudo invokes the askpass helper, the helper saves the controlling terminal state, disables echo, and checks for desktop support with an invisible OSC challenge containing an arbitrary short token.
On challenge start, Audatty blocks keyboard and mouse input to the originating session and allows only the sudo handler to send terminal input until the dialog ends or `snippet finished` arrives, whichever happens first.
Audatty responds with the same token, and the snippet waits briefly for the response, using 300 ms as the initial timeout.
Only a matching response confirms desktop support.
After a match, the helper remains ready to read the credential and emits an invisible `challenge done` message carrying the token and the reported user, host, and command information when available.
The terminal parser validates and forwards that message to an application-owned per-connection coordinator, allowing Audatty to open the credentials dialog.
If the challenge times out, the snippet emits an invisible `snippet finished` message carrying the token and uses normal terminal sudo.
The snippet uses a cleanup trap to send `snippet finished` on other protocol exits as well.
On receiving `snippet finished`, Audatty immediately retires the token, cancels any queued sudo-handler data for it, and sends no further data for it.
If the credentials dialog is open when `snippet finished` arrives, Audatty releases session input, disables the dialog controls, briefly shows a message, and closes the dialog.
If the dialog ends first, including after send, cancellation, or timeout, Audatty releases session input at that point.
Data already handed to the SSH transport cannot be recalled.
The message is best effort because an uncatchable termination or disconnected session can prevent its delivery.
The coordinator binds one pending request to the connection attempt and opens the Swing dialog with the session's effective sensitive sequences.
Ignore additional sudo requests for that connection while the dialog is open.
After explicit approval and vault access where required, the coordinator sends the response through the sensitive-input boundary.
The helper reads the complete framed response, verifies the challenge token, and acknowledges receipt as its last protocol step before returning the value to sudo.
The helper keeps echo disabled until it receives the response or the request ends, then restores the prior terminal state.
The acknowledgment confirms receipt of the complete framed response, not successful sudo authentication.
Cancellation, expiry, disconnect, and uncertain delivery retire the request without an automatic retry.

## Constraints and design obligations

- The remote shell invokes a short-lived askpass helper that waits on the controlling terminal with echo disabled and restores its prior terminal state on all recoverable exits.
- Define a versioned, bounded protocol with request identity, explicit availability, response framing, cancellation, and expiry.
- Check that the request still belongs to the original live SSH connection and is pending before sending.
- Block keyboard and mouse input and other non-sudo terminal input to the originating session from challenge start until the dialog ends or `snippet finished` arrives, whichever happens first.
- Remote output and all reported metadata are untrusted; a request is not proof of the remote host, user, command, or originating process.
- A process able to write to the terminal can request credentials; sending requires deliberate operator confirmation.
- Do not claim that direct-connection-only use is a cryptographic guarantee against forwarded or nested terminal output.
- Limit and sanitize metadata for display, and do not put command lines, passwords, raw request frames, or arbitrary remote text into logs or persistent semantic evidence.
- Use Audatty's sensitive-input boundary to protect captures, logs, terminal history, MCP output, and diagnostics.
- Report recoverable failures with safe, actionable diagnostics and record the same safe reason in the appropriate log.
- Support an explicit `-A` or `--askpass` through desktop askpass as well as ordinary sudo; preserve explicit stdin and non-interactive modes and provide ordinary sudo as a fallback and recovery path.
- Reject values that cannot safely be represented as one askpass response, including newlines and other protocol control characters; never truncate a saved sequence.
- Keep secrets in the existing vault or transient input only; persist at most the sequence identifier and lookup key.
- Store the reported user and host as separate bounded fields so delimiter characters cannot cause key collisions, and define normalization and validation explicitly.
- Bound remembered entries and evict the least recently used entries when the bound is reached.
- Label the suggested sequence as based on the reported user and host, alongside the verified SSH destination.
- Check again that the selected sequence is effective for the current session before sending.
- Update the relevant ADRs and user documentation to explain the new opt-in behavior and the trust distinction.

## Validation

Verify parser bounds and malformed requests, session and request binding, preselection and stale sequence handling, vault locking, explicit confirmation, and cancellation and expiry.
Test fabricated, colliding, malformed, and numerous reported user and host identities.
Verify that keyboard and mouse input and other non-sudo terminal input are blocked from challenge start and resume when the dialog ends or `snippet finished` arrives, whichever happens first.
Exercise actual sudo and the helper in a controlled fixture, including failure cases and terminal state restoration.
Verify ordinary sudo fallback in unsupported clients and unavailable desktop sessions.
Verify the OSC challenge, matching and mismatching tokens, the 300 ms timeout, and acknowledgment only after the complete credential response is received.
Verify with a pseudo-terminal that the challenge and credential response are not echoed and that the previous terminal state is restored after completion, timeout, or another catchable exit.
Delay helper startup and verify that the credentials dialog cannot send a response before the helper is ready.
Verify that a matching response produces `challenge done` with the reported context and allows the credentials dialog to open.
Verify that timeout, cancellation, and other catchable exits send `snippet finished` and that Audatty sends no further data after receiving it.
Verify that `snippet finished` disables an open dialog, briefly displays a message, and closes it.
Verify that receiving `snippet finished` cancels queued sudo-handler data and that already dispatched data is reported as having an uncertain outcome where appropriate.
Run GUI tests headlessly or on an isolated display under the repository test policy.

## Builder decisions

Choose the exact control-sequence number, encoding, bounds, persistence representation, and supported shell mechanics to fit the existing project.
Show command arguments only when they can be obtained reliably, and do not persist them; display an unavailable indication otherwise.
Determine whether the existing companion can be retired without breaking an explicitly supported workflow, and migrate or document any transition.
