# Mark production and other environments

Mark the environment of a profile so that you can tell a production server apart before you type.

## When to use it

A command that is harmless on a test server can cause an outage in production, and their terminals look alike.

Mark the environment to:

- recognize a production session before you type,
- tell apart test and production servers that have similar names,
- have every risky paste into production reviewed.

## Before you start

Select a saved profile, or one of its sessions.

## Steps

1. Choose {menu:connection.environment}.
2. Choose **PRODUCTION**, **TEST**, **DEVELOPMENT** or **UNSPECIFIED**.
3. Select **OK**.
   The profile icon changes color, and open terminals of the profile show a badge.

## Result

| Environment | Icon | In the terminal |
|---|---|---|
| Production | ![](img/environment-production.svg) Red | A badge and a red border around the terminal |
| Test | ![](img/environment-test.svg) Amber | A badge |
| Development | ![](img/environment-development.svg) Teal | A badge |
| Unspecified | ![](img/environment-unspecified.svg) Gray | Nothing |

For a production profile, Audatty asks you to review every paste that raises a warning, even when the profile normally pastes at once.

## If it fails

- **The command says to select a profile.** Select a saved profile, not a group or a temporary connection.

## Related topics

- {topic:term.paste}
- {topic:term.appearance}
