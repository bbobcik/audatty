# Command-line options and links

Start Audatty with an option to review a saved connection or workspace at once.

| Option | Effect |
|---|---|
| `--open server:SOURCE:PROFILE` | Asks you to review and open that saved connection |
| `--open audatty://connection/v1/server:SOURCE:PROFILE` | The same, written as a link |
| `--workspace "NAME"` | Reviews the connections of a named workspace |
| `--help`, `--version` | Prints the options or the version |

Use one of `--open` and `--workspace` at a time.
Both only ask, so nothing connects until you accept.

If Audatty is already running with the same profile folder, a second start reports that the profile is in use.

See {topic:session.workspaces}.
