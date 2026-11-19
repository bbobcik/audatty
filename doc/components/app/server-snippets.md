# Server Snippets

Open **Session → Shell and Input → Target Server Snippets** from a connected session.
Select Bash, Zsh, fish, or Generic and choose **Review Snippet** to see the draft in Command Editor.
The draft stays bound to the same SSH connection attempt until it is sent.
Send applies the session's paste inspection and paste policy.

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
The copy skips existing files and reports how many files were copied or skipped.
Run it again to fill in missing files.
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
