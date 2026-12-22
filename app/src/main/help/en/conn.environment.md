# Mark production and other environments

Mark the environment of a profile so that you can tell a production server apart before you type.

## Before you start

Select a saved profile, or one of its sessions.

## Steps

1. Choose {menu:connection.environment}.
2. Choose **Production**, **Test**, **Development** or **Unspecified**.
3. Confirm the choice.
   The profile icon changes color, and open terminals of the profile show a badge.

## Result

| Environment | Icon | In the terminal |
|---|---|---|
| Production | Red | A badge and a red border around the terminal |
| Test | Amber | A badge |
| Development | Teal | A badge |
| Unspecified | Gray | Nothing |

For a production profile, Audatty asks you to review every paste that raises a warning, even when the profile normally pastes at once.

## If it fails

- **The command says to select a profile.** Select a saved profile, not a group or a temporary connection.

## Related topics

- {topic:term.paste}
- {topic:term.appearance}
