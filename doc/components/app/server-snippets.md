# Server Snippets

Open **Session → Shell and Input → Target Server Snippets** from a connected session.
Select Bash, Zsh, fish, or Generic and choose **Review Snippet** to see the draft in Command Editor.
The draft stays bound to the same SSH connection attempt until it is sent.
Send applies the session's paste inspection and paste policy.
The Command Editor confirms ordinary line breaks for a server snippet, so the multiline confirmation does not open a second dialog.

## Install into the foreground account

Choose **Install…** and select one shell plus any Generic snippets.
To identify the current shell, choose **Detect foreground shell…** and start the copied read-only command at the intended prompt.
This also works after switching to a service account.
If the shell cannot be identified, choose it manually.
Select each file or installer, edit file destinations, then choose **Prepare selection** to review the exact rendered contents.
The connection variables still describe the original SSH login.
The foreground account supplies the effective home directory for installation.

**Copy launch command** puts one printable command on the clipboard.
Paste it at the chosen shell prompt and start it yourself.
Shell history and clipboard history can retain the entire selection, including expanded variable values.
The command verifies the decoded script before starting it and requires `base64` and `sha256sum`.
For a large selection or private variable values, choose **Save script file…**, deliver the file by your chosen method, run `sh /path/to/script` in the desired account and remove the saved copies when finished.

The installer inspects all selected changes and prints the effective account, locations and proposed actions in the terminal.
**Foreground review** shows the reports received by the originating connection.
If tmux filters the reports, check the preview in the foreground pane.
Type the displayed confirmation at that prompt to apply, or press Enter at the confirmation prompt to cancel.
**Back** prepares a fresh selection after the earlier foreground process exits.
Changed targets require fresh inspection.
If the connection or an installer stops during application, check the per-item results and inspect the target again.
Managed settings take effect at the next applicable shell or application startup.
To remove a managed block, delete its matching `# >>> Audatty … >>>` and `# <<< Audatty … <<<` lines and the contents between them.
The runner uses private temporary files; a forced process kill can leave private scratch files on the target.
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
Saved connection values win first, followed by the nearest ancestor group, ranked matching tags, the selected `.env`, and application values.
An explicitly empty value wins at its scope.
Temporary sessions use the built-in context, the selected `.env`, and application values.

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
Audatty quotes their results for the selected shell.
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
| `\@@{name}@@` | Literal `@@{name}@@` |

## Built-ins

Shell integration, the color prompt preset, public-key installation, and sudo Askpass have Bash, Zsh, and fish variants.
The timeout setup and tmux companion are available for Bash.
The public-key installer takes a reviewed OpenSSH `.pub` file.
The account setup snippets can change the remote shell or write files under its home directory when executed.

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
