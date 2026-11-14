# ADR 0024: Transient credentials and settings migration

## Decision

Audatty settings contain the IDs and labels of sensitive text entries and the MCP endpoint and authorization mode.
They contain no sensitive text values or MCP bearer tokens.
Audatty prompts for terminal text at the point of use and sends it only to the connection attempt selected when the prompt opened.
Token mode starts listening only after the user enters a token for the running MCP endpoint.
Stopping the listener ends that credential's lifetime.

The first provider for future A01 recall will be a bounded volatile cache scoped to the current profile and live connection attempt.
The user must opt in for each credential and explicitly release it to the bound attempt.
The provider must cap entries and bytes, expire entries after at most 15 minutes, and clear values on deletion, attempt replacement, disconnect, or shutdown.
Missing, expired, or mismatched entries prompt for re-entry.
This release does not enable recall or an OS credential store.

## Migration and recovery

Legacy settings stay readable as nonsecret preferences.
Ordinary writes are blocked while known legacy credentials remain, and MCP token mode requires a fresh token even when the old file contains one.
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
