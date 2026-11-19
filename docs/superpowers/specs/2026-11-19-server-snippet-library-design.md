# Local server snippet library

## Intent

Users can customize the scripts offered by **Target Server Snippets**, copy out the bundled sources, and add scripts of their own for Bash, Zsh, and fish.
Snippets can use Audatty's built-in variables, scoped configuration values, and a nearby `.env` file before the resulting script opens in the session-bound Command Editor.
This design covers the picker, its file library and renderers, and the handoff to the Command Editor.
The existing command review, target continuity, and paste inspection govern submission.
Desktop Sudo companion activation remains part of its SSH-attempt-bound approval workflow. [Desktop Sudo workflow](../../../doc/adr/0024-transient-credentials-and-settings-migration.md#sudo-companion-evaluation)

## Approaches

- **Comment headers, selected.** Each shell variant carries its own ID, name, description, and template type.
  A self-contained variant can be added or shared as one file.
  Variants of the same snippet may have shell-specific descriptions and bodies.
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
Read one contiguous block of `#~# ` metadata comments in the leading preamble of each UTF-8 source file.
The block can follow a first-line shebang, blank lines, and ordinary shell comments, and it precedes the first executable line.
The first metadata line, `#~# audatty-snippet: <id>`, identifies the snippet.
After that first metadata line, the first line without the `#~# ` prefix ends the block.
The picker displays the name and description as plain text.

```bash
#!/usr/bin/env bash
# This snippet works with the account's existing prompt.
#~# audatty-snippet: shell-setup
#~# name: Set session label
#~# description: Print the configured session label.
#~# template-type: variables
printf 'Session label: %s\n' @@{session_label:-Unlabeled}@@
```

Require one nonblank ID in the first metadata line and one nonblank `name` and `description` each.
`version` defaults to `1` and `template-type` defaults to `none`.
An unknown header version, unknown field, or repeated single-value field gives a metadata error.
Normalize line endings while preserving the script, including ordinary comments, blank lines, and any shebang before the metadata block.
Strip the metadata block before displaying or sending the rendered script through the Command Editor.
Raw source copies retain the header for editing, and incidental `#~# ` lines outside the metadata block are part of the script.

## Lookup, diagnostics, and export

For each `(id, shell)`, choose a valid local variant first and use its metadata and body together.
An absent local file uses the bundled variant if one exists.
A present but invalid, unreadable, or unsupported override gives an actionable diagnostic for that entry.
Keep the unusable entry visible with its error so the user can repair or remove it, and keep other entries available.
Report the candidate's safe path and reason in the UI and application log, without script text, rendered values, or arbitrary exception payloads.
Enumerate the three shell directories shallowly, read regular files within a size limit, and reject paths that leave the local snippets directory through links.
Load or refresh the library off the Swing event dispatch thread.
Review and rendering use one snapshot of the variant, its required assets, the applicable saved configuration, the selected `.env` file, and the captured connection attempt.
The snippet's Command Editor stays pinned to that exact attempt through Send.
To use a different session or a reconnected session, open its snippet picker and create a fresh review.

In the existing connected-session picker, show the effective source as **Local** or **Built-in** and display the local path where applicable.
Reopen the picker or use **Refresh** to see external edits.
**Copy Built-in to Local** exports every bundled Bash, Zsh, and fish template, including metadata and placeholders, plus their supporting files.
Write the editable UTF-8 source with LF line endings.
Skip existing destinations without opening or replacing them.
Use ordinary exclusive file creation so an existing destination is preserved even when it appears during export.
Copy required assets before their main template and report a failure if a required asset cannot be copied.
Continue copying files for the other variants after an individual copy failure.
After export, show the library path and counts for copied and skipped files, report any problems, and refresh the picker.
The user can edit the copied sources in any editor, including Audatty's existing Snippet Editor.

Built-in renderers declare their required helper assets by fixed name.
Keep those assets under a sibling `<id>.d` directory for the selected shell variant.
A local variant uses its local helper when present and the matching bundled helper when absent.
A present but unusable helper gives a diagnostic and blocks review of that variant.
A bundled variant uses its bundled helper so its source label describes the whole script.
Asset files are supporting inputs to their owning renderer and are excluded from picker discovery.

## Configuration variables

Store key-value variable definitions in Audatty configuration at application, group, tag, and saved-connection scope.
Use the existing source-qualified scope identities and profile tag ranking used by Input Sequences.
For imported profiles with an editable Audatty overlay, save connection-scoped variables in that overlay using its existing stable profile key.
Profiles from sources without writable overlays can inherit variables through their applicable scopes.
Older settings without variable definitions load as empty maps.
Edit each scope's local keys in its existing configuration surface and show the winning saved scope alongside each effective configuration key in connection settings.

Resolve each key independently from the saved connection, then ancestor groups from nearest to farthest, then matching tags in the existing ranked order, then the selected `.env` file, then application defaults.
The first definition wins, including an explicitly empty string.
Removing a definition reveals the next applicable value.
A temporary connection without a saved identity uses the selected `.env` file, application variables, and built-in session values.
Resolve variables from the latest saved settings when creating a review, using the original connection attempt and its source-qualified profile identity.
If the saved identity is unavailable, report the stale context so the user can reopen the picker for a current connection.

Keys are case-sensitive and match `[A-Za-z_][A-Za-z0-9_]*`.
The `audatty_` prefix belongs to read-only built-in variables and is rejected for user-defined keys at every scope and in `.env` files.
Values are single-line text for scripts, and credentials belong to the app's existing credential workflows.
Reject line breaks and control characters before rendering.

### Built-in variables

| Name | Value |
| --- | --- |
| `audatty_app_name` | Application name. |
| `audatty_version` | Audatty build version. |
| `audatty_shell` | Selected snippet shell as `bash`, `zsh`, or `fish`. |
| `audatty_connection_name` | The original saved profile's name, when available. |
| `audatty_host` | Host in the verified SSH binding. |
| `audatty_port` | Port in the verified SSH binding. |
| `audatty_username` | Account in the verified SSH binding. |
| `audatty_environment` | The session's assigned environment as `development`, `test`, or `production`, when assigned. |

Context-dependent built-ins are unset when their source has no value.
An unrecognized name in the reserved namespace gives an unknown-built-in diagnostic so typos can be repaired.

### Snippet `.env` files

Resolve `.env` while reviewing a local snippet with a renderer that expands variables.
Use the directory containing the selected local script as the starting point, including for a local override of a built-in.
Packaged variants have no local starting directory and use built-in context and scoped configuration.

1. Look for `.env` in the current directory.
2. If it is present, read and validate that file as a whole and stop searching.
3. If the current directory is Audatty's profile root (`$AUDATTY_DIR`) or five parent moves have already been made, end the search with no file.
4. Move to the parent directory and repeat.

Check for `.env` at the initial directory, at the profile root if reached, and at the fifth parent if reached.
Keep all candidate paths within the resolved profile directory, including through links, and apply the local template reader's bounds to file reads.
The first present file is the only `.env` source, even if it is empty or contains only comments.
Treat an unreadable, non-regular, or invalid candidate as a review error and discard all of its entries.
Continue looking upward only after confirming the current `.env` path is absent.
Show and log the safe file location, the line number when available, and a recovery message that identifies the invalid record type without including its text or value.

Read UTF-8 with LF or CRLF line endings.
Skip blank lines and lines whose first non-whitespace character is `#`.
Every other line must contain a valid variable name and `=`, followed by a possibly empty value.
The first `=` separates the key and value.
Trim surrounding spaces and tabs from the key and the raw value.
If the resulting value starts with a single or double quote, require a separate matching quote at the end and retain only the text between them.
Treat the value as literal text, including any `#` after the assignment starts, additional `=`, and backslashes.
Reject malformed assignments, unmatched outer quotes, duplicate keys, reserved keys, and invalid value characters with the same file-level rejection.
Read the file as key-value data for the current review.

## Template rendering

- **`none`** returns the script after metadata removal and line-ending normalization, with placeholder syntax treated as literal text.
- **`variables`** resolves references from configuration, the selected `.env` file, and built-in context, then opens the rendered script directly in the Command Editor.
- **Specialized built-in types** use the renderer names below and keep the current shell restrictions, inputs, and transformations.
  Those types are recognized only for their corresponding built-in IDs and supported variants.
  A local override for a specialized variant declares the matching type so the app supplies the same inputs, including the shell timeout policy and reviewed `.pub` file.
  The top-level source of a specialized variant can also use the same variable references for its selected shell.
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
Specialized renderers own the existing `@@NAME@@` fields and helper transformations specific to their inputs.
The fish public-key template invokes the rendered POSIX installer as a fish-quoted `sh -c` argument.
Rendering builds text locally for explicit review.
Treat script text, substitutions, and display metadata as data.
Derive source paths from the validated shell and ID, and derive helper paths from the renderer's fixed asset names.

### Variable expressions

Use the same syntax in Bash, Zsh, and fish templates.
These expressions expand in Audatty before review.

| Form | Result |
| --- | --- |
| `@@{name}@@` | The resolved value, or an empty string when unset. |
| `@@{name-default}@@` | The default when unset. |
| `@@{name:-default}@@` | The default when unset or empty. |
| `@@{name?}@@` | Reject review when unset and identify the missing key. |
| `@@{name:?}@@` | Reject review when unset or empty and identify the missing or empty key. |
| `@@{name@U}@@` | Uppercase the full value. |
| `@@{name@u}@@` | Uppercase the first character and preserve the rest. |
| `@@{name@L}@@` | Lowercase the full value. |
| `@@{name@Q}@@` | Produce a shell-literal representation of the value for the selected shell. |

The case operators use locale-independent Unicode casing before shell quoting. [Bash parameter expansion](https://www.gnu.org/software/bash/manual/html_node/Shell-Parameter-Expansion.html)
`@Q` makes the selected shell's literal representation the new value, which Audatty then inserts as one data operand using the usual quoting step.
For example, with `label` set to `two words`, `printf '%s\n' @@{label}@@` prints `two words` and `printf '%s\n' @@{label@Q}@@` prints `'two words'`.
An unset value with `@U`, `@u`, `@L`, or `@Q` expands to the empty string.
An explicitly empty value with `@Q` produces the selected shell's quoted representation of an empty string.
One operator is allowed per expression.

Default text is literal and may be empty, and its whitespace is preserved.
Apply the same single-line and control-character rules to defaults as to configured values.
The first `}@@` closes the expression, and a nested `@@{` in an unescaped expression is a template error.
In expansion mode, a backslash directly before `@@{` escapes the complete expression through its closing `}@@`.
Remove that one backslash and copy the expression verbatim without lookup, transformation, or shell quoting.
Preserve earlier adjacent backslashes and continue scanning after the escaped token.
For example, `\@@{name}@@` renders as `@@{name}@@`.
An escaped opener without a closing delimiter also gives a template error in expansion mode.
Treat malformed or unsupported expressions as template errors with the path and line number.
Use a standard error and recovery message for required values.
Template authors place each expression as a whole unquoted data operand, such as a `printf` value argument with a fixed format string.
Use the selected shell's literal quoting for resolved values and defaults so shell metacharacters and spaces remain data in those positions.
Render tokens from the source once and treat the resulting substitutions as final text.
Application logs record the failure reason and the affected key or source location without resolved values or script text.

## Verification and rollback

- Characterize all six bundled actions across their supported shells before refactoring their catalog representation.
  Check public-key quoting, the timeout policy values, helper expansion, and the Bash-only timeout choices.
- Verify discovery and metadata errors, a local override and deletion back to built-in, isolation across shell variants, and malformed override diagnostics.
  Cover Unicode text, Windows line endings, links outside the profile root, duplicate fields, and invalid or unknown values.
  Verify the `#~# ` block is absent when showing the script in the Command Editor and retained in a raw export.
  Check that an optional shebang, preamble comments or blank lines, and lookalike lines in the body survive rendering.
- Verify persisted variable round trips, empty legacy defaults, reserved keys, the existing tag order, and per-key resolution across all four scopes.
  Include a virtual overlay and a temporary connection, and verify that endpoint built-ins use the captured verified binding.
- Verify `.env` discovery at the script directory, an ancestor, the profile root, and the fifth parent, including the root and depth stop conditions.
  Cover an empty nearest file, a farther file shadowed by the nearest one, a sixth-parent file outside the search, unreadable candidates, escaping links, and precedence against scoped and global values.
  Check quotes, comments, duplicate keys, reserved keys, and mixed valid and invalid lines.
  Verify whole-file rejection and check that diagnostic output contains a path and available line number while omitting the input record.
- Check `none` with literal markers and exercise quoted configuration values and defaults in Bash, Zsh, and fish using a local shell fixture.
  Cover unset, empty, required, malformed, and unsupported expressions, the three case operators, and literal escaped placeholders with operators, adjacent backslashes, and a following ordinary expansion.
  Verify that `@Q` produces a reusable literal for spaces, quotes, backslashes, and dollar signs in each selected shell, and distinguish its result for unset and explicitly empty values.
  Verify substitutions happen once even when a value contains a placeholder.
- Verify export with existing overrides, existing assets, an interrupted copy, a destination created concurrently, and a refresh after export.
  Cover invalid file kinds or escaping links at export destinations, and open an exported typed template again after editing it, including fish public-key and a shared helper.
  Verify that no test writes to the user's live profile.
- Check variable editing, effective-value provenance, the snippet picker and its source labels, and Command Editor handoff using an isolated Swing display.
  Verify zero SSH writes before Send for an added snippet.
  Exercise switching the selected session and reconnecting both during rendering and after the Command Editor opens, and verify that only the original live attempt can receive the reviewed script.
  Verify that an error reaches both the user and the log.
- A missing `snippets` directory is the normal first-run path and requires no migration.
  To restore the bundled version of one variant, move its local source out of the shell directory and refresh the picker.
