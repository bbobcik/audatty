# Snippet variables

A snippet variable is a named value that a snippet template inserts, so that one snippet fits many servers.

## Why it matters

One snippet often needs a different value on each server, such as a path or a service name.

Variables let you:

- keep one template for servers whose log folders differ,
- set a default for most servers and change it for a few,
- use the name or address of the current server in a command.

## Where to set them

Use the **Snippet Variables** page of {menu:application.preferences}, of a group or profile, or the tab of a tag.

## Which value wins

1. The saved connection.
2. The closest group above it.
3. The best matching tag.
4. The `.env` file next to the snippet.
5. The platform of the connection.
6. The application setting.

An empty value also wins at its place.

## Platform values

A tag can state the Linux platform of its servers, see {topic:conn.tags}.
Its connections then get variables such as `platform_ssh_unit`, which is `ssh` on Debian and `sshd` on the RHEL family.
{topic:ref.snippet-variables} lists them.

A connection has at most one platform.
A tag on the connection, or a parent of that tag, comes before a tag on a group, and a closer group before a farther one.
Among equals, Ubuntu comes before Debian, and a tag with a version before one without it.
When the remaining tags still disagree, no platform applies and Audatty names them.

The **Snippet Variables** page of a connection shows the platform, the tag it comes from and the source of each value.
**Target Server Snippets** shows the platform of the session.
The platform describes the saved connection, so after `ssh` to another host or inside a container it can be wrong.

The values are the defaults of the distribution.
Set a variable with the same name on the connection, group or tag where a server differs.

## In a template

Write `@@{name}@@` to insert a value, or `@@{name:-default}@@` to use a default when it is empty.
Audatty quotes the value for the shell, so write the expression without quotes around it.
To insert a value without quotes, such as a command with arguments, write `@@{name@R}@@` and see {topic:ref.snippet-variables}.

Built-in values start with `audatty_`, for example `audatty_host` and `audatty_username`.
{topic:ref.snippet-variables} lists them all, with every expression.

Variables are stored in plain text, so do not put secrets in them.

## Related topics

- {topic:input.snippets}
- {topic:ref.snippet-variables}
- {topic:trust.sensitive-text}
