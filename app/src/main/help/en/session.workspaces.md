# Save and open workspaces

A workspace remembers a set of saved connections and, if you want, how their windows were arranged.

## When to use it

Some tasks always need the same servers, arranged the same way, and opening them one by one takes time.

Save a workspace for:

- the servers that you check each morning,
- the nodes that you watch during a release or an incident,
- switching between the server sets of different projects.

![](img/screens/save-workspace.png)

## Before you start

Open the sessions that you want to keep, using saved profiles.

## Steps

1. Choose {menu:workspace.save}.
2. Enter the **Workspace name**.
3. Give each session a role, which is the name it has in the workspace.
4. Keep **Include window arrangement** ticked to remember windows and panels.
5. Select **Review**, check the list and select **Save Workspace**.
6. To open it later, choose {menu:workspace.open} and pick the workspace.
7. Review each connection and accept the ones that you want.

## Result

The accepted sessions open.
Audatty reports the roles that are missing or that you declined.
A workspace holds no passwords and no terminal text.

{menu:workspace.save-as} saves the current sessions under another name.
{menu:workspace.manage} renames or deletes workspaces.

## If it fails

- **A connection is missing.** Its profile was removed or changed.
- **The name is in use.** Choose another name, or use {menu:workspace.save} to update the loaded workspace.
- **The workspace has changed.** Open {menu:workspace.manage} again and check the current entry.
- **The workspaces cannot be read or stored.** Check that you can read and write `workspace-profiles-v1.json` in the `.audatty` folder.

At startup, Audatty restores the arrangement of its windows and opens no connections.

## Related topics

- {topic:session.windows}
- {topic:ref.command-line}
