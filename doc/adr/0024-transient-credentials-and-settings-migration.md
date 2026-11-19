# ADR 0024: Transient credentials and settings migration

## Decision

Audatty settings contain the IDs and labels of sensitive text entries and the MCP endpoint and authorization mode.
They contain no sensitive text values or MCP bearer tokens.
Audatty prompts for terminal text at the point of use and sends it only to the connection attempt selected when the prompt opened.
Token mode starts automatically when the profile has a permanent token verifier.
Audatty generates the permanent token on request and shows it once for copying.
A private profile file contains its version, salt, and digest.
Rotation and revocation invalidate the previous token and the listener's outstanding authorization.
A temporary token entered with no permanent token configured expires when the listener stops.

The sensitive-text vault replaces the original attempt-scoped recall cache.
It stores up to 128 explicitly saved values of up to 2,048 characters in a separate authenticated, encrypted file.
The user chooses a 2-to-32-digit PIN on first use, and a fresh salt feeds PBKDF2-HMAC-SHA-256 with 600,000 iterations.
AES-256-GCM uses a fresh nonce for each atomic replacement.
On Windows, user-scoped DPAPI adds account protection to the encrypted file.
Vault data decrypted for use is cleared on manual lock, application exit, and when the Windows session monitor detects a workstation lock.
One-time sends require no vault access, and all sends require an explicit operator action and the original connection-attempt guard.

## Migration and recovery

Legacy settings stay readable as nonsecret preferences.
Ordinary writes are blocked while known legacy credentials remain, and MCP token mode requires explicit token setup even when the old file contains a token.
The application exposes a migration report with counts and classifications.
Before approving migration, the user must recover or replace the old credentials and review saved commands, sequences, and anti-idle text for embedded secrets.
Preserve the clean labels and IDs so users can identify what to re-enter.
An entry label that contains its credential requires manual correction.
The scan looks for known credential values still present in settings and counts free-form command and sequence fields for review.
It cannot identify unrelated secrets that were embedded in free-form text.

Require private profile and settings access and account for pre-existing settings backups before replacing the legacy file.
On Windows, check the profile folder and settings file Security tabs for the current owner and remove unintended access by other principals.
On POSIX systems, restrict the profile directory to mode `0700` and settings to mode `0600`.
If the check reports an unknown owner, location or backup, keep the legacy file and resolve the problem with the owner before continuing.
Move those copies out of the profile into separately protected storage, or remove them personally after verifying recovery.
Audatty does not create a new plaintext backup or read backup contents.
The main application holds the profile lock, and migration validates that the reviewed file still matches before its atomic replacement.
If migration fails or the user cancels, the original settings remain available to the owner.
After commit, restore access by entering the replacement credentials or by consulting the protected copy the operator chose to retain.
Restart Audatty before changing the migrated settings.
File replacement cannot erase filesystem history, snapshots, or independently created copies.

## Live communication

Capture is local, bounded, and starts only when the user explicitly opens the viewer.
Closing the viewer clears the captured packets.
An accepted sensitive send closes the current viewer and disables raw capture for that connection attempt.
Remote echo may appear on the interactive terminal, but no subsequent bytes from that attempt are eligible for raw capture.

## Sudo companion evaluation

Choose **Enable sudo Askpass** in **Terminal > Target Server Snippets** to select a shell template and open it for review in the Command Editor.
After sending the reviewed snippet to the connected interactive shell, use `sudo COMMAND` or `sudo -A COMMAND`.
The Bash and Zsh variants install a session-only alias, and fish uses a session-only function.
The snippet leaves an existing sudo alias or function in place and preserves explicit stdin and non-interactive authentication modes.
Each wrapped invocation creates a private executable Python 3 helper and cleans up its temporary directory when the invocation ends.
When sudo requests a password, the helper uses an invisible terminal challenge to request an Audatty dialog and reads the response with terminal echo disabled.
The dialog distinguishes Audatty's verified SSH destination from the server-reported host, user, and command, and requires the operator to confirm before sending.
Remembered selections contain only a sensitive sequence identifier and the reported user and host; the value remains in the existing vault.
The terminal response cannot be recalled once handed to SSH, and the end signal is best effort if the process or connection ends unexpectedly.
If the desktop challenge is unavailable before a request starts, the wrapper falls back to normal terminal sudo.
The helper needs Python 3, an interactive TTY, and an executable temporary directory in the remote account's home.
Use `command sudo` for the shell's ordinary sudo behavior, or remove the wrapper using the undo command in the snippet.

Keep the companion optional and separate from the credential cache.
`sudo -A` can invoke an unprivileged helper and read its response from a private pipe.
The optional desktop companion uses a dedicated SSH session channel for one expiring request tied to the active Audatty attempt.
The Swing prompt displays Audatty's verified destination and account.
The operator opens it from the pending request on that session.
Send the value only after the operator approves this request and clear pending state on cancel, timeout or disconnect.
An authenticated host can still misuse a released credential, and a process running as the remote user may impersonate the helper.
Keep the default terminal flow available when the helper is absent, SSH policy prevents a second session channel, or PAM requires a conversation beyond askpass.
A separate disposable Ubuntu 24.04 container verified the local sudo/PAM boundary with a synthetic account and a sudo policy limited to `/usr/bin/true`.
With standard input closed and no TTY, the approved helper response succeeded, and the incorrect response, cancelled helper and absent helper all failed.
The four cases ran without container networking and with sudo timestamp reuse disabled.
This covers the helper's stdout contract with sudo and the fixture's PAM configuration.
The disposable OpenSSH fixture verifies that two live sessions under the same SSH account resolve their own requests and that an SSH channel limit keeps the existing terminal available.
Managed hosts may have different PAM policies or temporary directory execution restrictions.

See the [`sudo.conf` manual](https://www.sudo.ws/docs/man/1.9.11/sudo.conf.man.pdf) for the helper interface and the [`sudoers` manual](https://www.sudo.ws/docs/man/1.9.14/sudoers.man.pdf) for `pam_askpass_service`.
