# Snippet variables

A snippet variable is a named value that a snippet template inserts, so that one snippet fits many servers.

## Where to set them

Use the **Snippet Variables** page of {menu:application.preferences}, of a group or profile, or the tab of a tag.

## Which value wins

1. The saved connection.
2. The closest group above it.
3. The best matching tag.
4. The `.env` file next to the snippet.
5. The application setting.

An empty value also wins at its place.

## In a template

Write `@@{name}@@` to insert a value, or `@@{name:-default}@@` to use a default when it is empty.
Audatty quotes the value for the shell, so write the expression without quotes around it.

Built-in values start with `audatty_`, for example `audatty_host` and `audatty_username`.

Variables are stored in plain text, so do not put secrets in them.

## Related topics

- {topic:input.snippets}
- {topic:trust.sensitive-text}
