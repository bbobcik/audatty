# Migrate saved credentials

Older settings files can contain secrets in plain text, and this moves them into the vault.

## When to use it

A secret in plain text can be read by anyone who gets a copy of the file, for example from a backup.

You need this when:

- your settings come from an older version that stored secrets,
- Audatty refuses to save because old credentials remain.

## Before you start

Make sure that you have each credential somewhere else too.

## Steps

1. Choose {menu:trust.credential-migration}.
   Audatty checks the settings file.
2. Read what the window lists, and review any command that it marks as needing review.
3. Confirm that you have recovered the credentials and reviewed the commands.
   Audatty moves the values and reports that the migration is done.
4. Restart Audatty.

## Result

The settings file no longer holds the secrets.
Until you migrate, Audatty can refuse to save some settings.

## If it fails

- **The window says that there are no legacy credentials.** Nothing needs to be done.
- **The migration stops.** Follow the recovery text in the message, and keep the old settings until it succeeds.

## Related topics

- {topic:trust.sensitive-text}
- {topic:ref.storage}
