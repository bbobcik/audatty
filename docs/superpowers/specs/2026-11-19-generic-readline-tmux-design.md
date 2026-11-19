# Generic server snippets for Readline and tmux

## Intent

Offer two independently reviewable account presets under **Generic** in Target Server Snippets.
The login homes on two of the three inspected servers had closely matching Readline and tmux files, while the third had neither dotfile.
The installers must therefore handle both existing configuration and a first installation.

## Approaches

| Option | Ctrl+arrows inside tmux | Consequence |
| --- | --- | --- |
| A | Offer unprefixed pane switching as an optional third snippet. | The baseline leaves Ctrl+Left/Right available for word movement in a pane. |
| **B (selected)** | Include all four unprefixed pane bindings in the tmux preset. | One chord selects a neighbouring pane, matching both configured accounts. |

With B, the Readline Ctrl+Left/Right bindings provide word movement outside tmux.
Inside a pane, the standard Emacs-mode bindings Alt+B and Alt+F provide backward and forward word movement.

## Presets

- **Readline editing and completion** (`readline-editing`) uses case-insensitive completion with hyphen/underscore matching, marks directory symlinks, and avoids duplicating text after the cursor during completion.
  In Emacs mode, Up/Down search history by the typed prefix, Home/End move to the line boundaries, and Ctrl+Left/Right move by words.
  Cover the normal and application-cursor arrow sequences emitted by Audatty.
  Use Readline functions shared by Readline consumers and leave bell style to the account.
  When creating a default `~/.inputrc`, include the readable system `/etc/inputrc` before the preset.
- **tmux session defaults** (`tmux-session-defaults`) enables mouse support, numbers windows and panes starting at 1, and keeps 20,000 history lines per pane.
  Bind Ctrl+Left, Ctrl+Right, Ctrl+Up, and Ctrl+Down in the root key table to select the adjacent pane in the corresponding direction.
  Prefer `tmux-256color` if the server has that terminfo entry, fall back to `screen-256color` if available, and otherwise use tmux's configured terminal type.
  Let tmux manage alternate-screen switching and UTF-8 using its normal capabilities.
  The existing Bash tmux timeout companion remains a separately selected installation.

## Installation and review

The proposed local layout is `$AUDATTY_DIR/snippets/generic/<id>.sh`, with the existing metadata, discovery, local override and copy-all rules.
Define a Generic source as a POSIX sh script and present the complete invocation in Command Editor.
Render variable operands for the inner sh interpreter before quoting the script for transport through Bash, Zsh, or fish.
For a Generic template, `audatty_shell` is `generic`, the selected catalog category.
The user reviews the actual command and sends it through the existing session-bound paste path.

Each installer adds or updates one clearly marked block in the account's active configuration file.
Respect an explicit `INPUTRC` and an existing tmux user configuration in the standard home or XDG location.
Use `~/.inputrc` and `~/.tmux.conf` for fresh default installations.
Preserve unrelated content and file permissions, leave identical installations untouched, and report an ambiguous target or damaged marker pair before writing.
Report the selected path, how to activate the changes, and which block to remove to undo the preset.
Activation of changes in a running program is an explicit user action.

## Acceptance

Review and run both drafts from Bash, Zsh, and fish in disposable local homes.
Verify actual Readline bindings and tmux root-table bindings, including a direct check that Ctrl+Right selects the pane on the right.
Exercise first install, repeat install, preservation of existing settings, and local template discovery and export.
Verify variable transport with quotes and backslashes through all three calling shells.
Use local fixtures for every installation check and keep live server inspection read-only.
