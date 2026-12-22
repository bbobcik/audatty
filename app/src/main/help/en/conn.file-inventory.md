# File inventory

A file inventory lists servers from a JSON file that someone else maintains.

![](img/screens/file-inventory.png)

## Before you start

You need a UTF-8 JSON file with `"schemaVersion": 1` and a `profiles` list.
Each profile needs an `id`, a `name`, a `host` and a numeric `port`, and it can have an `account` and `metadata`.
The file can be up to 4 MiB with up to 10,000 profiles.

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

## If it fails

- **The window lists problems.** Correct the file at its source, then select **Refresh**.
- **The file is unavailable.** You can browse the last copy that was read, with its time shown.
  Connecting needs a current copy.

## Related topics

- {topic:conn.openssh}
- {topic:conn.find}
