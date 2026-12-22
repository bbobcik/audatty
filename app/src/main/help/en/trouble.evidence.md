# Export incident evidence

Save a reviewed text file about a session to attach to a ticket.

## When to use it

A ticket needs facts, but copying them by hand is slow and can carry private data with it.

Export evidence to:

- hand a problem to a colleague or a support team,
- attach a record to a ticket,
- note what you saw during an incident.

![](img/screens/incident-evidence.png)

## Before you start

Show the session concerned, and select any terminal text that you want to include.

## Steps

1. Choose {menu:diagnostics.evidence}.
2. Under **Evidence to include**, choose the parts.
3. Enter **Operator notes**.
4. Select **Preview**.
5. Read the whole preview.
6. Select **Redact Selection** for anything private that remains.
7. Save the file.

## Result

You have a local text file.
Nothing is sent anywhere.

The automatic redaction can miss things, so your review is what protects private data.

## If it fails

- **Terminal selection is unavailable.** After a reconnect or after sensitive text, Audatty withholds terminal excerpts.

## Related topics

- {topic:trouble.log}
- {topic:term.capture}
