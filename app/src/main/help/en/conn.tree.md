# Connection tree and groups

The **Connections** tree holds your groups, your saved profiles and the sessions that are open now.

## When to use it

With more than a few servers, finding the right one and knowing which are open becomes the problem.

Use the tree to:

- group servers by customer, site or role,
- set a shared value once on a group instead of on every server,
- see which saved servers have an open session.

![](img/screens/connection-tree.png)

## Open it

The tree is on the left of the main window.
Choose {menu:view.connections} to show or hide it.

## Controls

| Action | Result |
|---|---|
| Select a profile | Shows its settings on the right |
| Double-click a profile, or press Enter | Opens a session |
| Select an open session | Shows its terminal |
| Right-click a row, or press Shift+F10 | Lists the actions for that row |

Use these menu commands to organize the tree:

- {menu:connection.add-group} creates a group inside the selected group.
- {menu:connection.add-profile} creates a profile inside the selected group.
- {menu:connection.duplicate} copies the selected profile or group.
- {menu:connection.move-group} moves the selected item to another group.
- {menu:connection.move-up} and {menu:connection.move-down} change its position within its group.
- {menu:connection.rename-group} renames a group.
- {menu:connection.remove-profile} and {menu:connection.remove-group} delete items.

The buttons of the workspace strip offer the same editing commands.

## Defaults and limits

- Open sessions are listed below their profile and are not saved.
- A session in bold is the one that the session commands act on.
- Profiles that come from OpenSSH or from a file inventory cannot be edited here.
- The commands that rename, move or remove work only on your own groups and profiles.
  If a message asks for a local group or profile, select one of those first.
- To move or remove a group, you need another group outside it that can take its contents.
- A profile's icon color shows its environment: red for production, amber for test, teal for development.

## Related topics

- {topic:conn.profile}
- {topic:conn.inheritance}
- {topic:conn.find}
- {topic:conn.environment}
