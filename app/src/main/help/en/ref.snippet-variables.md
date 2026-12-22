# Snippet variable reference

This page lists the built-in variables and the expressions that a snippet template can use.

## Built-in variables

| Variable | Value | Empty when |
|---|---|---|
| `audatty_app_name` | The application name from the settings | Never |
| `audatty_version` | The version of Audatty | Never |
| `audatty_shell` | `bash`, `zsh`, `fish` or `generic`, after the snippet's category | Never |
| `audatty_connection_name` | The name of the saved connection | The session has no saved connection |
| `audatty_host` | The host that the session connected to | The connection is not known |
| `audatty_port` | The port that the session connected to | The connection is not known |
| `audatty_username` | The account that the session signed in with | The connection is not known |
| `audatty_environment` | `production`, `test` or `development` | The environment is unspecified |

You cannot set these yourself, and names that start with `audatty_` are reserved.
A template with an unknown `audatty_` name is rejected.

## Platform variables

A connection with a platform also gets these, see {topic:input.variables}.
Unlike the built-in variables, you can set your own value for each of them.

| Variable | Value |
|---|---|
| `platform_id` | `debian`, `ubuntu`, `rhel`, `fedora`, `suse`, `alpine` or `arch` |
| `platform_family` | `debian`, `rhel`, `suse`, `alpine` or `arch` |
| `platform_version` | The version from the tag |
| `platform_service_manager` | `systemd`, `openrc`, `upstart` or `sysvinit` |
| `platform_service_ctl` | The program that controls services |
| `platform_ssh_unit` | The SSH server service |
| `platform_cron_unit` | The cron service |
| `platform_firewall_unit` | The default firewall service |
| `platform_time_unit` | The default time synchronization service |
| `platform_pkg` | The package manager |
| `platform_pkg_install` | The command that installs packages, for use with `@R` |
| `platform_pkg_refresh` | The command that refreshes the package lists, for use with `@R` |
| `platform_admin_group` | The group whose members may use `sudo`, not set on SUSE, Alpine, Arch and RHEL 6 |
| `platform_auth_log` | The sign-in log file |
| `platform_syslog` | The general system log file |
| `platform_ca_dir` | The folder for additional CA certificates |
| `platform_ca_bundle` | The combined CA certificate file |
| `platform_ca_update` | The program that rebuilds the CA certificate file |

A variable is not set where the platform has no usable default, such as a log file on a system that keeps only the journal.
Without a version on the tag, or with one that Audatty does not know, only values that all supported releases share are set.
A tag for an old release therefore needs its version.

## Expressions

`name` stands for a variable and `text` for your own text.

| Expression | Result |
|---|---|
| `@@{name}@@` | The value, or nothing when the variable is not set |
| `@@{name:-text}@@` | `text` when the variable is not set or is empty |
| `@@{name-text}@@` | `text` only when the variable is not set |
| `@@{name:?}@@` | Stops with a message when the variable is not set or is empty |
| `@@{name?}@@` | Stops with a message only when the variable is not set |
| `@@{name@U}@@` | The value in capital letters |
| `@@{name@L}@@` | The value in small letters |
| `@@{name@u}@@` | The value with a capital first letter |
| `@@{name@Q}@@` | The value with its shell quotes kept as part of the text |
| `@@{name@R}@@` | The value without quotes, see below |

Audatty quotes every result for the shell, except with `@R`, so write no quotes around an expression.
To keep an expression as text, write a backslash before it.

## Values without quotes

Use `@R` when the value has to act as part of the command, such as a command with arguments, a list of options or a path with `~` or `*`.
With `tool` set to `apt-get install`, `@@{tool}@@ nginx` gives `'apt-get install' nginx`, which fails, and `@@{tool@R}@@ nginx` gives `apt-get install nginx`.

| Expression | Variable is not set | Variable is empty |
|---|---|---|
| `@@{name@R}@@` | Stops with a message | Nothing |
| `@@{name@R?}@@` | Stops with a message | Nothing |
| `@@{name@R:?}@@` | Stops with a message | Stops with a message |
| `@@{name@R:-text}@@` | `text` without quotes | `text` without quotes |
| `@@{name@R-text}@@` | `text` without quotes | Nothing |

`@R` does not combine with `@U`, `@L`, `@u` or `@Q`, and it is not allowed for `audatty_` variables.

A value without quotes runs as code, so a `;` or `$(…)` in it takes effect.
Read the complete command before you send it, and use `@R` only where you know the value.

## Your own variables

A name starts with a letter or `_` and continues with letters, digits or `_`.
A value is one line without control characters.

Set values in Audatty, see {topic:input.variables}, or in a file named `.env` next to a local snippet.
Audatty reads the nearest such file, from the snippet's folder up to the `.audatty` folder.
Each line is `name=value`, a comment that starts with `#`, or empty.

## Where expressions work

Expressions are replaced in a local snippet whose header contains `#~# template-type: variables`, and in the built-in snippets that have a template type, such as **Service status**.
In a snippet without a template type, the text stays as it is.

Input sequences that are not sensitive replace expressions too, with two differences.
A variable without a value or a default stops the send, and there is no `.env` file or `audatty_shell`.

The header of a local snippet with the file name `my-snippet.sh` looks like this.

```
#~# audatty-snippet: my-snippet
#~# name: My snippet
#~# description: What it does.
#~# template-type: variables
```

## Related topics

- {topic:input.variables}
- {topic:input.snippets}
- {topic:input.sequences}
- {topic:ref.snippets}
