# Install server snippets in the foreground account

Approved on 2026-11-19.
The subsequent operator-confirmation and launch-method decisions in [ADR 0029](../../../doc/adr/0029-foreground-snippet-installation.md) supersede the original GUI Apply, retained Back and client-to-PTY frame design below.
The wizard prepares a selection as a reviewed command or local script, the operator starts it at the intended prompt, and the foreground process requests approval after inspection.
Back prepares a fresh run.
The accepted walkthrough uses an SSH connection opened as `operator`, a foreground shell running as `svc-app`, an editable file destination, and one installer that updates a managed Readline block.

## Intent and scope

Make **Install…** in **Target Server Snippets** the place to install persistent shell setup, account configuration, and rendered files.
It replaces **Upload as File…** and the proposed SFTP Snippets pane.
The user can still review a snippet in Command Editor and copy the built-in sources and helpers to the local library with **Keep Existing** or **Replace Existing**.
Ordinary SFTP transfers follow their existing workflow.
Implement the feature in the native Swing client for Bash, Zsh, fish, and the Generic POSIX sh category.
The example service-report file in the mockup is a fixture for a custom snippet.

## Approaches considered

| Approach | Consequence | Decision |
| --- | --- | --- |
| Copy rendered scripts through SFTP, individually or from a virtual Snippets folder | Simple delivery to the SFTP account, with separate steps to install hooks or apply account configuration. | Superseded by the install wizard. |
| Run inspection and installation over separate commands | The prompt is available during review, but the operator can leave a service account or change the foreground host between commands. | Considered for interactive convenience. |
| Keep one temporary foreground process from inspection through review and apply or cancel | The tab is occupied during the review, and both phases inherit the service account, host, environment, and working directory chosen by the operator. | Selected. |

Built-in and custom installers implement the same **inspect, preview, apply** contract.
Progress-only execution and installer-driven interactive questions were considered.
A combined preview lets the operator approve the actual effects of the batch in one place.
Shell setup takes effect at the next applicable shell startup.

## Wizard and target

1. Open **Install…** from the connected session’s snippet picker.
   Show the originating connection separately from the reported foreground host, effective account, home and detected shell.
   Start discovery with an explicit user action at an available foreground shell prompt.
   A fixed bootstrap may gather the read-only context before snippet selection.
   Support first-time setup on an account that has never installed Audatty’s shell integration.
   When prompt readiness cannot be established, show the bootstrap for the operator to start at their chosen prompt, then wait for its handshake.
   A password prompt, active application, alternate-screen editor or unsubmitted command must never receive a speculative command.
2. Preselect the detected interactive shell and let the operator choose one of Bash, Zsh or fish for this run.
   Show Generic snippets alongside the selected shell, once per catalog entry.
   Distinguish evidence about the current shell from a login-shell suggestion.
   An unknown shell leaves the choice to the operator.
   Changing the target shell changes the available variants and the preview.
3. Choose eligible snippets, show their effective local or built-in source, collect declared inputs such as a reviewed public key, and allow editing each file destination.
   The picker’s current entry can be preselected if eligible.
   The existing variable resolver supplies values without prompting.
   Make the rendered local installer source available for review before **Inspect selection**, because inspection will execute that source under the foreground account.
4. **Inspect selection** starts or reuses the temporary foreground process and pins the rendered selection.
   The combined preview groups effects by snippet and shows the resolved destination, proposed action, and whether another shell or application startup is needed.
   A file exposes its exact rendered contents.
   An installer describes the actual settings or managed block it would change.
   **Back** retains the foreground session and invalidates the old approval before reinspection.
5. **Apply changes** authorizes the displayed effects for that batch.
   **Cancel** before Apply leaves target configuration untouched and releases the prompt.
   The result shows a per-item outcome and the applicable activation instructions.
   The selected shell’s startup files run through its ordinary startup sequence.
   A Readline preset can take effect when a new Readline application starts, while tmux settings can require a new tmux server.
   The wizard leaves activation in the current session to the operator.

## Catalog, compatibility and destinations

Retain the contiguous metadata comment block after an optional shebang and keep rendering type independent of installation behavior.

```sh
#!/bin/sh
#~# audatty-snippet: service-report
#~# name: Service environment report
#~# description: Print the effective account and working directory.
#~# template-type: none
#~# install-type: file
#~# install-path: ~/.local/bin/service-report.sh
id -un
pwd
```

| Metadata | Wizard behavior |
| --- | --- |
| `install-type: file` | Write the rendered UTF-8/LF body to one reviewed path. Install the file as data, with any executable permission or startup integration handled explicitly by an installer. |
| `install-type: installer` | Invoke the inspect/apply entry points under the snippet category’s interpreter. Generic uses POSIX sh. |
| Absent `install-type` | Keep the entry available through manual review. Old user files, including exported copies of former built-ins, acquire wizard behavior only after an explicit metadata update or replacement. |
| `install-path` | Optional editable suggestion for a file. An omitted path requires the operator to enter one before inspection. |

Keep local-first lookup, asset overrides, `.env` precedence, and metadata stripping.
Malformed or conflicting metadata gets an entry-specific diagnostic, with other entries available.
Restore a bundled variant through the existing explicit local replacement option.
Use the existing connection-scoped configuration semantics for snippet variables, including the SSH meaning of `audatty_username` and `audatty_host`.
The wizard labels the effective installation identity separately.
Resolve `~/` against the foreground environment’s home and display the resulting absolute path, especially when the effective account and SSH login differ.
Accept an absolute file path or a home-relative suggestion as literal path data.
Shell evaluation of the path is unnecessary.
Keep the three-shell renderers and use raw POSIX sh file content for Generic.
If the source, required inputs, shell, path or resolved variables change after review, use the reviewed snapshot or require a fresh preview.

## Built-in coverage

| Snippets | Install behavior |
| --- | --- |
| Shell integration and color prompt for Bash, Zsh and fish, and timeout for Bash | Persist shell-specific setup using identifiable source files or managed blocks in the applicable interactive startup sequence. Install Bash timeout after prompt setup. Explain the appropriate next startup. |
| Sudo Askpass variants | Review the persistent shell helper and any existing alias or function conflict. Preserve the existing authentication and sensitive-input flows. |
| SSH public-key variants | Take a user-selected public key through the existing validation path. Inspect the foreground account’s target and report an existing entry as already installed. |
| Bash tmux timeout companion | Inspect the helper destination, prerequisites, contents and required mode. Report the changes needed to install or update the companion. |
| Generic Readline and tmux presets | Split their existing managed-block operations into read-only inspection and revalidated apply. Retain the existing rules for target discovery, links, permissions, malformed markers and surrounding content. |

Use the appropriate effective startup location for the selected shell, including user configuration directories.
Include every startup file, source file and directory creation in the preview.
Treat Bash login startup chains and custom dotfile layouts explicitly: if installation depends on a startup file that the selected shell will not read, explain the prerequisite or preview the complete additional change.
Prevent conflicts when several selected snippets legitimately update the same startup file by composing their edits as one reviewed change with a deterministic order.
Keep the connection’s configured Hold Shell duration client-supplied.
Manual **Review Snippet** continues to produce its existing shell command, including for bundled variants that gain an installer adapter.

## Foreground execution and protocol

Use the original terminal attempt and a single foreground coordinator for inspection, review and application.
Run selected installer scripts as children of that coordinator so their interpreter and exit status are scoped per item.
The user can deliberately start it inside a service profile, nested SSH, a container or tmux.
Probe the real foreground context through that path.
An SSH-side command or SFTP transfer authenticated as the original login cannot stand in for it.
If the terminal path filters the protocol, time out with a recovery instruction to try a suitable prompt or enable the needed terminal passthrough.
Target first-time bootstrap and file installation on Unix accounts with POSIX sh and standard utilities.
Running a shell-specific installer also requires its selected interpreter.
Check extra dependencies per snippet during inspection, such as Python 3 for the optional tmux timeout companion.
Keep unrelated snippets available when an optional dependency is missing.

Give snippet installation a versioned private OSC message family with a bounded parser and typed events, following the pattern in ADR 0027.
Define a public installer-author contract and ship a helper or examples for producing valid messages in the supported interpreters.
The contract needs a handshake, foreground identity, per-item planned effects or already-current status, end of inspection, per-item apply outcomes, failure and orderly completion.
Give each run and inspection revision distinct identifiers and scope events to the original terminal attempt, the selected item and the current phase.
Accept only well-formed, size-limited fields and expected transitions.
Display remote text as plain text, and keep raw scripts, transcripts, resolved variables and arbitrary remote output out of application logs.
An OSC report supplies observations for the wizard, while Apply authority comes from the local user action.
Correlation identifies the pending review and cannot authenticate arbitrary code on the remote account.

Send client decisions and rendered content through a bounded, framed input path owned by the foreground coordinator.
Keep ordinary typing, paste, replay, automatic hold and competing desktop or MCP terminal writers from interleaving with that path.
Prevent protocol bytes left in the input queue after foreground-process loss from being interpreted as shell commands.
A tested fail-closed transport and clean TTY restoration on normal exit, cancellation and interrupt are release conditions.
Preserve paste inspection, sensitive-mode checks and the existing MCP authorization boundaries.
The wizard requires no new remote-control MCP operation.

## Publication, interruption and recovery

Inspection may use private ephemeral workspace for the run and must leave the user’s target files untouched.
The custom installer contract requires side-effect-free inspection of the target configuration.
Local custom installers are executable code trusted by the operator; the protocol does not sandbox their behavior.
Carry the inspected state and exact approved effects into apply.
Revalidate target identity, content, entry type and relevant permissions immediately before publication.
A changed destination requires fresh review.
If two selected items make incompatible claims on the same path, identify both and block Apply until the conflict is resolved.
For file snippets distinguish create, replace and already current, preserve existing access settings on replacement, and stage writes before publishing.
When the final file destination is a symbolic link, display its resolved target and let the operator select that path explicitly and inspect again.
Preserve the symbolic link itself and identify dangling links as blocked destinations.
Bundled managed-config installers retain their reviewed, preset-specific path resolution.
Show any prerequisite directory creation and any special-file or unresolvable-link problem during inspection.
Forbid silent expansion of an approved operation into further changes.

Apply in reviewed order and stop on the first unresolvable change or failure.
Preserve completed outcomes and identify skipped, pending or unconfirmed items separately.
Cancellation during apply stops subsequent work and reports any change already published.
Connection loss, process loss or a pane switch invalidates control of that run and prevents an automatic resend.
Offer fresh inspection on the actual target to recover an unconfirmed result.
Use the same safe reason and recovery text in UI and application diagnostics.
Provide removal or undo guidance for managed blocks where the installer knows it.
Each file publication is protected individually; batch results can include a mixture of completed and pending effects.

## Engineering handoff and acceptance

Keep metadata, local resolution and rendering with the snippet library, wire parsing in terminal core, and wizard state, approval and attempt ownership in the app session layer.
Keep Swing widgets out of the parser and SSH transport.
Remove the replaced snippet-upload entry point and its private plumbing when callers permit, preserving shared transfer functionality.
Leave OSC allocation, wire encoding, temporary bootstrap implementation and Swing component layout to the builder within the constraints above.

- Exercise first-time discovery from Bash, Zsh and fish, a shell override, an unknown shell, and Generic shown once.
- Demonstrate a login as one user and installation under a different effective account and home, including through a nested terminal context.
- Verify a mixed file/installer batch, edited and omitted paths, already-current results, a legacy override, custom protocol participation and a missing public-key input.
- Exercise the basic flow without Python and verify the explicit destination choice for valid and dangling file symlinks.
- Verify startup ordering and repeat installation for bundled hooks, plus Readline and tmux preservation of local edits.
- Exercise Back, Cancel before Apply, partial failure, disconnection, stale preview, duplicate or malformed OSC, and a late response after reconnect.
- Verify input isolation and return to the original prompt, including loss of the foreground coordinator with input in flight.
- Use disposable accounts or fixtures for write tests, and isolated displays for Swing checks.
