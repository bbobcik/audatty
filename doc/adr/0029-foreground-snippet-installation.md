# ADR 0029 Foreground snippet installation

## Decision

The wizard launches separate Inspect and Apply commands at the intended foreground shell prompt.
Inspect stages one immutable revision and exits; Apply carries the exact verified review digest and runner identity.
The saved-script fallback retains inspection and manual confirmation in one foreground process.
A shell can retain the complete launch command, including recoverable variable values, in its history.
The script file is for operator-managed delivery and removal.
Changing the selection, destinations, or migration choices requires a newly inspected revision.
The GUI observes progress and sends no input to an installer in response to a report.

## Evidence

An interactive Bash PTY fixture granted credit to one reader, queued eight inert bytes, and killed its foreground process group.
Readline subsequently held all eight bytes as an unsubmitted command.
Delaying delivery until the process group exited gave the same result.
A normal run delivered the marker to its intended reader and left an empty shell draft.
The tests observed the draft without executing it.
A private socket stayed bound to its original peer in the same schedules, but establishing a route to that peer inside arbitrary nested sessions would impose a new connection requirement.

## Staged wizard protocol v2

The originating SSH attempt grants the wizard a revocable input capability for its lifetime.
It blocks target keyboard, mouse, operator, sudo, anti-idle, and MCP writes while permitting explicit capability-owned commands through normal paste inspection.
Other sessions remain usable and the target row displays a lock alongside its connection and attention indicators.
A known busy prompt blocks launch; an unknown prompt requires operator acknowledgment.
An acknowledgment is consumed by one dispatch and must be checked again for another unknown prompt.
Local cancellation can revoke an uncommitted write but cannot recall a command after SSH accepts it.
No report or timeout automatically submits another command.

```text
8248;audatty-install;2;RUN;REVISION;PHASE;SEQUENCE;ITEM;KIND[;FIELDS…]
```

PHASE is `discovery`, `inspect`, or `apply` and sequence restarts at one per phase.
Discovery reports context and end.
Inspection reports context, ordered effects, contiguous manifest chunks, and inspection-end with record count, effect count, byte count, deadline, and SHA-256.
Apply reports context, effect-result, item result, failure, and end.
The existing 8192-byte frame bound applies, with at most 2048 observations and 1 MiB of decoded data per phase.
Effects remain limited to 256.
Reports are observations and never become executable command text.

The UTF-8 LF manifest starts with `audatty-plan;2` followed by `kind;id;field;hex-UTF8-value` lines.
Record order is retained and fields within each record are sorted lexically.
It binds context, rendered input digests, ordered effects, every retained work file's path and SHA-256, validation, migration choices, and the host-clock deadline.
Retained files include original snapshots, baseline metadata, parent identities, aliases, executable helpers, custom inspection state, and final file bodies.
The Java receiver validates canonical bytes, context, effects, ordering, counts, and digest before enabling Apply.
It also validates each record schema, matches input digests and item coverage against the locally prepared selection, and counts logical manifest records within the cumulative phase budget.
Apply retains this approved effect set and accepts completion only with every expected effect and item result.
Interrupted or missing results show their approved paths as unconfirmed alongside confirmed outcomes.

The private stage lives at `${TMPDIR:-/tmp}/.audatty-install-UID/RUN-REVISION`, owned by the effective UID with mode 700.
At most four revisions are retained in each registry, with a ten-minute approval window and a 64 MiB staged work limit.
Registry allocation, stage liveness, and publication use descriptor-held `flock` ownership.
Reclamation takes the registry and an inactive stage lock before removing an expired stage.
Only stages with the expected run/revision name, private ownership, explicit versioned identity, known entries, and an existing regular liveness file can be reclaimed.
Unverified scratch entries are preserved.
An identified incomplete stage without a deadline expires from its identity timestamp.
Apply pins the runner, manifest, and work bytes and verifies their identities before use.
The Linux context fingerprint includes boot identity, invoking shell PID and start identity, effective UID, home, physical cwd, effective startup root, TTY and tmux pane data.
A shell argument envelope captures non-exported Zsh `ZDOTDIR` without sourcing startup scripts.
The fingerprint independently binds the actual shell executable identity, Zsh root, and fish configuration root.
Changed scratch location or foreground identity requires new inspection.

All cooperating wizard and saved-script publishers use one account-wide host-local gate at `/tmp/.audatty-install-control-UID`, independent of scratch roots.
Acquisition is bounded to ten seconds.
Under this gate Apply revalidates runner-managed targets, checks the approval deadline, and atomically claims the revision before its first publication.
An admitted publication may finish after expiry while retaining live ownership.
Publication remains atomic per file, so failures can leave confirmed partial results.
Custom v1 installers retain their original helper contract and revalidation responsibility while running under the common gate.
The coordinator resolves custom and migration claims into the same destination namespace as built-in files and rechecks declared parent identities at publication admission.
Every custom write must be declared using the supported effect vocabulary; standalone removal is unsupported.

Known legacy metadata, markers, and exact source fingerprints are discovered only in common Bash, Zsh and fish startup locations.
Selected migrations bind backups and destinations into the review.
The runner verifies private recovery copies before changing the source, publishes separate replacements before disabling old files, and uses same-filesystem no-clobber relocation.
Combined comment and relocation actions report the successful comment separately if relocation fails.
Built-in adapters load helpers through their interpreter, allowing noexec staging.
Custom helpers retain executable-on-PATH behavior and receive a preflight failure when scratch cannot execute them.
Final staged shell startup files are parsed without sourcing real user startup files, with sanitized native parser profiles or an explicit Not checked result.
Saved scripts run the same final-content validation before manual approval.
The tmux capability probe uses a private home, a fixed noninteractive shell, and an inert command.
The foreground launcher refuses a carrier exceeding a 120 KiB shell argument before sending it, with saved-file recovery.

## Saved-script OSC observations v1

The selector is 8248 and the common fields are shown below.

```text
8248;audatty-install;1;RUN;REVISION;SEQUENCE;ITEM;KIND[;FIELDS…]
```

RUN is a client-generated 32-digit lowercase hexadecimal token unique to the prepared selection.
Revision and sequence are positive decimals, and item zero denotes the whole batch.
A fresh run starts with revision and sequence one.
Text fields are nonempty hexadecimal UTF-8 bytes without control or formatting characters.
Both BEL and ST terminate an observation.
The parser consumes malformed private reports and routes recognized reports directly to an installation listener.
Only a matching run and ordered sequence on the originating SSH attempt can update its preview.

| Kind | Additional fields |
| --- | --- |
| ready | Effective user, host, home and shell as text |
| effect | Item-local effect ID, action, path and summary as text |
| inspected | None |
| applying | None |
| effect-result | Effect ID and installed, current or skipped |
| result | installed, current, skipped or partial |
| failure | Allowlisted recovery reason |
| cancelled, end | None |

Actions are create, replace, current, mkdir, link or blocked.
Review is limited to 256 effects and 1 MiB of decoded effect metadata.
Exact file content comes from the captured local selection.
Terminal reports carry observations only and grant no authority to write files or terminal input.
