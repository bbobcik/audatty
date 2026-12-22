# File inventory

A file inventory lists servers from a JSON file that someone else maintains.
You can also export your saved profiles to such a file, for example to give them to your team.

## When to use it

A team often keeps its server list in one central place, and a copy typed by hand soon goes out of date.

Use a file inventory for:

- a list that your administrator maintains for the team,
- a list that a script exports from an inventory system,
- many servers that are added and removed often.

![](img/screens/file-inventory.png)

## Before you start

You need an inventory file in the format below.
Write it by hand, generate it with a script, or export your saved profiles as described below.

## The file

This example lists two servers:

```json
{
  "schemaVersion": 1,
  "profiles": [
    {
      "id": "web-01",
      "name": "Web 01",
      "host": "web01.example.com",
      "port": 22,
      "account": "operator",
      "metadata": {
        "inventory.environment": "PRODUCTION",
        "inventory.site": "Prague",
        "system.role": ["web"]
      }
    },
    {
      "id": "db-01",
      "name": "Orders database",
      "host": "db.example.com",
      "port": 22
    }
  ]
}
```

| Field | Required | Value |
|---|---|---|
| `id` | Yes | A name that is unique in the file. Keep it, so that your tags and favorites stay with the server. |
| `name` | Yes | The name in the tree |
| `host` | Yes | Host name or address |
| `port` | Yes | A number |
| `account` | No | User name |
| `metadata` | No | Facts that saved views can filter by |

In `metadata` you can use these three keys:

| Key | Value |
|---|---|
| `inventory.environment` | `UNSPECIFIED`, `DEVELOPMENT`, `TEST` or `PRODUCTION` |
| `inventory.site` | One text |
| `system.role` | A list of texts |

The file is UTF-8, up to 4 MiB with up to 10,000 profiles.
A field or key that is not listed here makes Audatty reject the file.

## Steps

1. Choose {menu:connection.file-inventory}.
2. Select **Choose File…** and pick the inventory file.
   Its profiles appear in the tree.
3. Select **Refresh** after the file changes.
   The tree shows the current profiles.
4. Open a profile as usual.

## Result

The profiles are read-only.
Your tags, views and favorites stay in your own settings and return with the same profiles.
Without an `account`, the connection review shows your local account name.

## Export your saved profiles

1. In the tree, select the group or profile that you want to start with.
2. Choose {menu:connection.file-inventory}, and then select **Export Profiles…**.
3. Tick the profiles to export.
   A tick on a group covers everything in it.
4. Clear **Include account names** if the readers must not see your user names.
5. Select **Export…** and choose the file.

The file contains only these fields of each profile:

| Field | Taken from |
|---|---|
| `id`, `name`, `host`, `port` | The profile |
| `account` | The user name of the profile, if you include account names |
| `inventory.environment` | Your environment mark, if the profile has one |

Passwords, key file paths, authentication methods, startup commands, port forwarding, routes, tags and terminal settings are not written.
A profile from OpenSSH or from a file inventory is not offered.
Names and host names can themselves be confidential, so share the file with care.

A reader who needs a jump host to reach a server has to set up that route separately.

## If it fails

- **The export is refused.** The message names the reason, and the profiles that cause it.
  Correct or untick them, or choose another folder, and export again.
  An existing file stays as it was.
- **The window lists problems.** Correct the file at its source, then select **Refresh**.
- **The file is unavailable.** You can browse the last copy that was read, with its time shown.
  Connecting needs a current copy.
- **A profile is unavailable or stale.** Select **Refresh**, and then select the profile again.

## Related topics

- {topic:conn.environment}
- {topic:conn.openssh}
- {topic:conn.find}
