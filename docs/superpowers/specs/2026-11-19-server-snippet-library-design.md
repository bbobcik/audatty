# Local server snippet library

## Intent

Users can customize the scripts offered by **Target Server Snippets**, copy out the bundled sources, and add scripts of their own for Bash, Zsh, and fish.
They can supply input values before reviewing the resulting script in the session-bound Command Editor.
This design covers the picker, its file library and renderers, and the handoff to the Command Editor.
The existing command review, target continuity, and paste inspection govern submission.
Desktop Sudo companion activation remains part of its SSH-attempt-bound approval workflow. [Desktop Sudo workflow](../../../doc/adr/0024-transient-credentials-and-settings-migration.md#sudo-companion-evaluation)

## Approaches

- **Comment headers, selected.** Each shell variant carries its own ID, name, description, and template type.
  A self-contained variant can be added or shared as one file.
  Variants of the same snippet may have shell-specific descriptions and variable declarations.
- **One sidecar per ID.** A separate file gives all shell variants a shared description and renderer declaration.
  A user must keep the sidecar with the scripts when copying a snippet elsewhere.
- **One library manifest.** A shared catalog is easy to scan in one file.
  Each addition or removal also requires an index edit.

## Files and discovery

Use `snippets` under Audatty's existing profile directory, normally `~/.audatty`.
Resolve the profile directory through the app's existing profile initialization so tests can use an isolated profile.
The supported paths are `snippets/bash/<id>.sh`, `snippets/zsh/<id>.zsh`, and `snippets/fish/<id>.fish`.
The lookup key is the stable ID and shell variant.
Use lowercase ASCII letters and digits with hyphens between segments, start with a letter, and accept only portable filenames.
Require the ID in a header to match the filename stem.
Each shell lists only the entries that have a variant for that shell.
Assign the built-in IDs `shell-integration`, `timeout`, `tmux-timeout`, `color-prompt`, `public-key`, and `sudo-askpass` so menu actions can preselect them independently of display names.
Package an explicit built-in resource index keyed by ID and shell so discovery works from the application JAR.
The index locates sources and the headers supply display metadata.

The bundled library and local library use the same versioned header syntax.
Read one contiguous block of `#~# ` metadata comments at the top of each UTF-8 source file, following an optional shebang.
The first metadata line, `#~# audatty-snippet: <id>`, identifies the snippet.
The first line without the `#~# ` prefix starts the script body.
The picker displays the name and description as plain text.

```bash
#~# audatty-snippet: shell-setup
#~# name: Set session label
#~# description: Print the label you enter for this shell.
#~# template-type: variables
#~# variable LABEL: Session label
printf 'Session label: %s\n' @@LABEL@@
```

Require one nonblank ID in the first line and one nonblank `name` and `description` each.
`version` defaults to `1` and `template-type` defaults to `none`.
Only the `variables` type accepts repeated `variable` declarations with distinct names.
An unknown header version, unknown field, or repeated single-value field gives a metadata error.
Normalize line endings for parsing and rendering while preserving the script body, its ordinary comments, and any shebang.
Strip the leading metadata block before displaying or sending the rendered script through the Command Editor.
Raw source copies retain the header for editing, and any `#~# ` lines inside the script body are preserved.

## Lookup, diagnostics, and export

For each `(id, shell)`, choose a valid local variant first and use its metadata and body together.
An absent local file uses the bundled variant if one exists.
A present but invalid, unreadable, or unsupported override gives an actionable diagnostic for that entry.
Keep the unusable entry visible with its error so the user can repair or remove it, and keep other entries available.
Report the candidate's safe path and reason in the UI and application log, without script text, rendered values, or arbitrary exception payloads.
Enumerate the three shell directories shallowly, read regular files within a size limit, and reject paths that leave the local snippets directory through links.
Load or refresh the library off the Swing event dispatch thread.
Review and rendering use one snapshot of a variant, including its input declarations and required assets.

In the existing connected-session picker, show the effective source as **Local** or **Built-in** and display the local path where applicable.
Reopen the picker or use **Refresh** to see external edits.
**Copy Built-in to Local** exports the selected shell's source template, including metadata and placeholders, plus any required supporting files.
Write the editable UTF-8 source with LF line endings.
Preserve each existing destination and report whether it was skipped or is unusable.
Use exclusive creation or a tested no-overwrite publication operation, including when the destination appears during export.
Publish a new main template after its required assets are usable so a partial export can be retried safely.
After export, show the saved path and refresh the picker.
The user can edit the copied sources in any editor, including Audatty's existing Snippet Editor.

Built-in renderers declare their required helper assets by fixed name.
Keep those assets under a sibling `<id>.d` directory for the selected shell variant.
A local variant uses its local helper when present and the matching bundled helper when absent.
A present but unusable helper gives a diagnostic and blocks review of that variant.
A bundled variant uses its bundled helper so its source label describes the whole script.
Asset files are supporting inputs to their owning renderer and are excluded from picker discovery.

## Template rendering

- **`none`** returns the body unchanged apart from line-ending normalization.
  It allows literal `@@NAME@@` text.
- **`variables`** prompts for named, single-line text values declared in the header before opening the Command Editor.
  Names match `[A-Z][A-Z0-9_]*` in both declarations and placeholders.
  Require each `@@NAME@@` to have a matching declaration and each declaration to be used.
  The template author places each token as a whole unquoted data operand, such as a `printf` value argument with a fixed format string.
  Substitute each value once as a literal for the selected shell, so spaces, quotes, and shell metacharacters in a value reach the reviewed script as data in those positions.
  Reject line breaks and control characters in values before rendering.
  Keep values in the current review only and allow an intentionally empty value.
- **Specialized built-in types** use the renderer names below and keep the current shell restrictions, inputs, and transformations.
  Those types are recognized only for their corresponding built-in IDs and supported variants.
  A local override for a specialized variant declares the matching type so the app supplies the same inputs, including the shell timeout policy and reviewed `.pub` file.
  The color-prompt variants can use either `none` or `variables`.

| Built-in ID | Shells | Bundled template type | Inputs and supporting files |
| --- | --- | --- | --- |
| `shell-integration` | Bash, Zsh, fish | `shell-integration` | Bash and Zsh use `integration-cwd.sh`. |
| `timeout` | Bash | `shell-timeout` | The session's hold duration and function. |
| `tmux-timeout` | Bash | `tmux-timeout` | The companion source `tmux-timeout.py`. |
| `color-prompt` | Bash, Zsh, fish | `none` | The shell-specific color preset. |
| `public-key` | Bash, Zsh, fish | `public-key` | The reviewed `.pub` file and, for fish, the POSIX installer source `public-key.sh`. |
| `sudo-askpass` | Bash, Zsh, fish | `sudo-askpass` | The wrapper body `sudo-body.sh`. |

Select renderers from a fixed app registry and treat unknown types as metadata errors.
Use the existing `@@NAME@@` convention and shell quoting helpers where they preserve the renderer's contract.
For built-in types, the renderer owns the meaning and placement of built-in placeholders and any helper transformations.
The fish public-key template invokes the rendered POSIX installer as a fish-quoted `sh -c` argument.
Rendering builds text locally for explicit review.
Treat script text, substitutions, and display metadata as data.
Derive source paths from the validated shell and ID, and derive helper paths from the renderer's fixed asset names.

## Verification and rollback

- Characterize all six bundled actions across their supported shells before refactoring their catalog representation.
  Check public-key quoting, the timeout policy values, helper expansion, and the Bash-only timeout choices.
- Verify discovery and metadata errors, a local override and deletion back to built-in, isolation across shell variants, and malformed override diagnostics.
  Cover Unicode text, Windows line endings, links outside the profile root, duplicate fields, and invalid or unknown values.
  Verify the leading `#~# ` block is absent when showing the script in the Command Editor and retained in a raw export.
  Check that an optional shebang, ordinary comments, and lookalike lines in the body survive rendering.
- Check `none` with literal markers and exercise quoted `variables` values in Bash, Zsh, and fish using a local shell fixture.
  Include characters that would otherwise change shell syntax and values that resemble another placeholder.
- Verify export with existing overrides, existing assets, an interrupted copy, a destination created concurrently, and a refresh after export.
  Cover invalid file kinds or escaping links at export destinations, and open an exported typed template again after editing it, including fish public-key and a shared helper.
  Verify that no test writes to the user's live profile.
- Check the picker, source labels, required input controls, and Command Editor handoff using an isolated Swing display.
  Verify zero SSH writes before Send for an added snippet and verify that no text from an obsolete attempt reaches a replacement connection after disconnect or reconnect during loading or rendering.
  Verify that an error reaches both the user and the log.
- A missing `snippets` directory is the normal first-run path and requires no migration.
  To restore the bundled version of one variant, move its local source out of the shell directory and refresh the picker.
