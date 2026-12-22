# ADR 0031: Raw snippet values

## Status

Accepted

## Date

2026-12-22

## Context

Every result of a snippet expression is quoted as one shell word.
This keeps a value as data, whatever characters it contains.
It also means that a variable cannot hold a command with arguments, a list of options, or a path that the shell has to expand.
`apt-get install` becomes `'apt-get install'`, which the shell reads as the name of one program.

The existing `@Q` operator adds a second level of quoting and does not help.

## Decision

Add the `@R` operator, which inserts the result of an expression without quotes.
The shell that runs the command then splits and interprets the text as if it had been typed there.

`@R` accepts the default and required-value operators after it, namely `-text`, `:-text`, `?` and `:?`.
It does not combine with the case operators or with `@Q`.

An unset variable stops `@R` even without `?`.
A raw value that silently disappears can change which command runs, for example when `sudo @@{tool@R}@@ nginx` loses its tool and runs `sudo nginx`.
An explicitly empty value inserts nothing, and `@R-` allows a value to be missing.

`@R` is refused for every `audatty_` variable.
Connection names, hosts and accounts can come from an imported source, so they must stay data.

## Consequences

A raw value is code.
A separator, a command substitution, a redirect or an unmatched quote in it takes effect.
This is the purpose of the operator, and the template author has to ask for it in each place.

The other protections stay as they were.
A value is one line without control characters, expressions inside a value are not expanded, and the operator reviews the complete text before it is sent or installed.
Paste inspection and the paste policy apply to that text.

A raw value has to suit the shell that runs it, because Audatty does not translate between fish and POSIX shells.

Templates that work today are unaffected, because `@R` was rejected as an unsupported operator before.
A local template that uses `@R` fails with that message in an older Audatty version.
