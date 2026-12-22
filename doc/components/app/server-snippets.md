# Server Snippets

Open **Session → Shell → Target Server Snippets** from a connected session.
Select Bash, Zsh, fish, or Generic and choose **Review Snippet** to see the draft in Command Editor.
The picker previews the selected source template before substitutions; **Review Snippet** shows the rendered command.
The draft stays bound to the same SSH connection attempt until it is sent.
Send applies the session's paste inspection and paste policy.
The Command Editor confirms ordinary line breaks for a server snippet, so the multiline confirmation does not open a second dialog.

## Install into the foreground account

Choose **Install…** and select one shell plus any Generic snippets.
To identify the current shell and account, choose **Detect** at a ready foreground prompt.
The wizard launches this read-only command automatically through the originating session's normal paste policy.
This also works after switching to a service account.
If the shell cannot be identified, choose it manually.
Select each file or installer, edit file destinations, then choose **Prepare selection** to review the exact rendered contents.
The connection variables still describe the original SSH login.
The foreground account supplies the effective home directory for installation.

The target session shows a lock while the wizard is open and rejects keyboard, mouse, and competing input writers.
Other sessions remain usable and target output continues.
Close or disconnect releases the lock without replaying blocked input.
If prompt readiness is unknown, check the foreground prompt and select the acknowledgment before launching an action.
Each launch consumes that acknowledgment.
A known running command or alternate-screen application blocks launch.
For custom executable sources or overridden helpers, Detect and check the reported foreground identity before Inspect.

**Inspect** stages the reviewed selection and returns to the shell without changing its target files.
**Foreground review** groups proposed effects by target and displays the reported account, host, home, directory, startup root, parser status, and approval deadline.
**Legacy migration** offers independent Move, Rename, and Comment out choices for recognized old snippets.
Move changes the directory and Rename changes the basename; selecting both composes one destination.
Renaming within a wildcard include directory may leave the file active.
Comment out disables only recognized code and preserves unrelated startup logic.
Relocation of a mixed file, collisions, links, and cross-filesystem moves are refused.
The review shows recovery copies under `~/.audatty-snippet-backups/`, outside the supported startup include locations.
Migration edits invalidate Apply immediately; Inspect again to approve their exact effects.
**Apply reviewed plan** automatically launches a separate command for that finalized review.
The review expires after ten minutes and is single-use.
Changed targets or foreground context require fresh inspection.
Native syntax validation shows **Not checked** when a safe parser invocation is unavailable, including Zsh with an unknown mandatory system startup hook.
A confirmed syntax error blocks publication.
If the connection or an installer stops during application, check confirmed effect results and inspect again; multi-file publication can be partial.
The review retains approved paths and marks missing outcomes as unconfirmed, including a pending relocation after a successful comment.
Closing the wizard revokes pending local sends but cannot recall a command already handed to SSH.
If tmux filters reports, use an intended foreground prompt with working passthrough or the saved-script fallback.

Commands can remain in shell history with expanded variable values.
Launch requires Linux foreground identity, `base64`, `sha256sum`, `flock`, and GNU-compatible publication utilities.
Built-in installation supports `noexec` staging; custom v1 reporting helpers require executable scratch space.
For a large selection or manual delivery, choose **Save script file…**, close the wizard to restore session input, deliver the file, run `sh /path/to/script` in the desired account, and remove saved copies when finished.
The saved script retains manual inspection and terminal confirmation; wizard migration choices require wizard Apply.
Managed settings take effect at the next applicable shell or application startup.
To remove a managed block, delete its matching `# >>> Audatty … >>>` and `# <<< Audatty … <<<` lines and the contents between them.
The runner retains at most four private staged revisions per scratch root for ten minutes; later allocation reclaims expired inactive stages.
A forced process kill can leave private scratch files until later reclamation.
Cleanup preserves scratch entries that cannot be verified as Audatty stages.
Before inspection the runner tests the local file utilities in its scratch directory, including permission preservation and no-clobber publication.
The current publication implementation uses GNU-compatible `cp`, `stat` and `mv`.

### Writing an installer

Declare `#~# install-type: installer` and implement `inspect` and `apply` under the snippet's interpreter.
The operator reviews the rendered source before starting it.
During installation Audatty sets `AUDATTY_INSTALL_PROTOCOL=1`, passes the phase as the first argument and sets `AUDATTY_INSTALL_WORK` to a private directory retained across both phases.
Use the ordinary standalone behavior outside this invocation.
During inspection, read the target and record reviewed state in the private directory.
Target changes belong in the apply phase after revalidation.
The helper is available on the child's `PATH` for all four snippet categories.

```sh
case "$1" in
    inspect) audatty-install-report effect report current "$HOME/.inputrc" 'Readline configuration inspected' ;;
    apply)   audatty-install-report result report current ;;
esac
```

Give each effect a unique lowercase ID beginning with a letter.
Report each effect's final result and exit successfully only when the phase completes.
Use `audatty-install-report failure target_changed` if the reviewed target has changed.
Installer output is private; the reporting helper carries structured observations to the GUI.
The full report vocabulary is in [ADR 0029](../../adr/0029-foreground-snippet-installation.md).

## Local templates

Place templates under the Audatty profile directory, normally `~/.audatty`.
Use `snippets/bash/<id>.sh`, `snippets/zsh/<id>.zsh`, `snippets/fish/<id>.fish`, or `snippets/generic/<id>.sh`.
Write Generic snippets in POSIX sh.
Command Editor shows the complete `command sh -c` invocation, quoted for pasting into any of the three login shells.
Start the ID with a lowercase ASCII letter and use lowercase letters, digits, and single hyphens between segments.
Audatty loads a local source before the matching built-in source.
The picker reports an invalid local source with its location so it can be repaired or moved.

**Copy Built-in to Local** exports every bundled template with its metadata and helper files across all four categories.
Helpers live in the sibling `<id>.d` directory and keep their fixed filenames.
Choose **Keep Existing** to fill in missing files.
Choose **Replace Existing** to overwrite existing regular files at bundled template and helper paths.
The copy reports how many files it copied, replaced, or skipped.
Choose **Refresh** to load external changes.

```bash
#!/usr/bin/env bash
#~# audatty-snippet: session-label
#~# name: Print session label
#~# description: Show the configured session label.
#~# template-type: variables
printf '%s\n' @@{session_label:-Unlabeled}@@
```

Place the contiguous `#~# ` block before the first command.
A shebang, ordinary comments, and blank lines can precede it.
The ID must match the filename stem.
`version` defaults to `1` and `template-type` defaults to `none`.
The optional `install-type` declares a rendered file (`file`) or a two-phase executable snippet (`installer`).
A local source without that field is manual-only, including an older copy of a bundled snippet.
Only a file can declare `install-path`, a literal absolute or `~/` destination suggestion.
Audatty strips the metadata block from the preview.
Use `variables` to enable expansion.
Copies of built-in installers retain their specialized template type and inputs.

## Variables

Use the **Snippet Variables** tab in application settings, the group or connection editor, or Manage Connection Tags to save plain-text values.
Saved connection values win first, followed by the nearest ancestor group, ranked matching tags, the selected `.env`, the platform of the connection, and application values.
An explicitly empty value wins at its scope.
Temporary sessions use the built-in context, the selected `.env`, and application values.

The platform comes from the tags of the saved profile and supplies `platform_` variables, listed in the `ref.snippet-variables` help topic.
`OrganizationSettings.platform` ranks tags by where they are assigned before their depth in the tag hierarchy, and `PlatformCatalog` holds the values.
The `platform_` prefix is not reserved.

For local templates that expand variables, Audatty looks for `.env` next to the script and then checks up to five parents through the profile root.
The first present file wins, including an empty file.
Use UTF-8, blank lines, `#` line comments, and single-line `key=value` definitions.
Surrounding spaces and tabs are trimmed and matched outer quotes are removed.
Keys are case-sensitive and use ASCII letters, digits, and underscores, beginning with a letter or underscore.
An invalid line rejects the whole file and Audatty displays the file and line where available.

Built-ins are `audatty_app_name`, `audatty_version`, `audatty_shell`, `audatty_connection_name`, `audatty_host`, `audatty_port`, `audatty_username`, and `audatty_environment`.
Connection-specific built-ins depend on the saved profile, verified SSH binding, or assigned environment.
The `audatty_` prefix is reserved.

Place expressions as whole unquoted data operands.
Audatty quotes their results for the selected shell, except for `@R`.
Generic snippets quote values for the inner sh interpreter and set `audatty_shell` to `generic`.

| Expression | Result |
| --- | --- |
| `@@{name}@@` | Value or empty when unset |
| `@@{name-default}@@` | Default when unset |
| `@@{name:-default}@@` | Default when unset or empty |
| `@@{name?}@@` | Require a defined value |
| `@@{name:?}@@` | Require a nonempty value |
| `@@{name@U}@@`, `@@{name@u}@@`, `@@{name@L}@@` | Uppercase all, uppercase the first character, or lowercase all |
| `@@{name@Q}@@` | The selected shell's literal representation of the value, passed as data |
| `@@{name@R}@@` | The value without quotes, interpreted by the shell; requires a defined value |
| `\@@{name}@@` | Literal `@@{name}@@` |

`@R` accepts `-default`, `:-default`, `?` and `:?` after it, and no case or `@Q` operator.
It is rejected for `audatty_` variables, because connection names, hosts and accounts can come from imported sources.
A raw value is code, so separators, substitutions and redirects in it take effect, see [ADR 0031](../../adr/0031-raw-snippet-values.md).

## Built-ins

Shell integration, the color prompt preset, public-key installation, and sudo Askpass have Bash, Zsh, and fish variants.
The timeout setup and tmux companion are available for Bash.
The public-key installer takes a reviewed OpenSSH `.pub` file.
The account setup snippets can change the remote shell or write files under its home directory when executed.

The Generic **Service status** and **Restart service** snippets branch on `platform_service_manager` and take the unit from the operator's `service_name`.
Both stop with `REQUIRED_SNIPPET_VARIABLE` when either is missing, use `sudo` for a non-root account that has it, and have no `install-type`, so the installation wizard does not offer them.
The platform rules are recorded in [ADR 0032](../../adr/0032-platform-tags.md).

The sudo Askpass snippet opens an Audatty credential dialog when sudo needs authentication in a supported direct SSH session.
The helper uses an invisible terminal challenge and falls back to ordinary terminal sudo if the desktop client is unavailable.
The dialog shows the verified SSH endpoint separately from the user, host, and command reported by the server.
It offers one-off input and the session's sensitive sequences, with the last selection suggested for the reported user and host.
Reinstall the snippet after upgrading an earlier installation, and replace an older local copy of the sudo template and helper when necessary.

### Generic account presets

**Readline editing and completion** enables case-insensitive completion, treats hyphens and underscores alike during completion, marks directory symlinks and skips already-completed text after the cursor.
In Emacs mode, Up/Down search history by prefix, Home/End move to the line boundaries and Ctrl+Left/Right move by words.
The preset respects `INPUTRC` and includes a readable `/etc/inputrc` when creating the default `~/.inputrc`.
Reopen the Readline application to use it.

**tmux session defaults** enables mouse input, numbers panes and windows from 1, and keeps 20,000 lines of pane history.
All four Ctrl+arrow keys select neighbouring panes without the tmux prefix.
For Readline word movement inside tmux, use Alt+B and Alt+F in Emacs mode.
The preset selects the first available terminfo entry from `tmux-256color` and `screen-256color`.
It updates the existing user configuration under the home or XDG configuration directory and uses `~/.tmux.conf` for a fresh installation.
Start a new tmux server or explicitly use `tmux source-file` with the reported path to reload a running server.

Both installers print the target path and the markers of the block to remove to undo the change.
They preserve surrounding text and file permissions, and report ambiguous paths and damaged markers before writing.
