# Generic Readline and tmux implementation plan

Use native execution in the current checkout with the executing-plans skill.
The [approved design](../specs/2026-11-19-generic-readline-tmux-design.md) defines the two presets, their bindings and the scope of remote installation.

## Global constraints

Keep the existing Bash default and session-bound Command Editor review.
Ship a single POSIX sh source per Generic preset and use local overrides and the existing copy-all operation.
Verify installations in disposable local homes.

## Review focus

Exercise fish's handling of literal backslashes, metacharacters introduced by variables, ambiguous tmux paths, damaged markers, and unrelated file content with an unterminated last line.

## Task 1 · Generic catalog and transport

- [ ] Add a rendering test to `ServerSnippetsTest` for a local Generic template with literal and variable data.
- [ ] Extend `SnippetShell` with Generic, wrap its final script as one argument to `command sh -c`, and separate body rendering from command preparation in `ServerSnippets`.
- [ ] Exercise both literal and variable templates, shell identity, fallback and the three existing shell variants.

## Task 2 · Installers and acceptance

- [ ] Register `readline-editing.sh` and `tmux-session-defaults.sh` in `catalog.index` with a shared `managed-config.sh` asset.
- [ ] Implement target selection and the tool-specific settings in their templates and one marked-block update in the helper.
- [ ] Use the render path to exercise installation, repeat installation, existing configuration, path ambiguity and malformed markers.
- [ ] Inspect effective Readline and tmux settings and exercise Ctrl+Right on a disposable local tmux server.
- [ ] Update the snippet guide and option reference, run focused Gradle tests and verify the complete exported library.

Each task is independently revertible in Git.
On a server, remove only the identified preset block to undo an installation.
