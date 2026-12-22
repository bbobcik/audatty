# Create and edit a profile

A profile saves the address, account and settings of a server, so that you can open it with one action.

## When to use it

Typing the host, port and user name each time is slow, and a typing mistake can lead to the wrong server.

Create a profile for:

- every server that you will visit again,
- a server that needs its own settings, such as another port or a tunnel,
- a server that you want in a saved workspace, or want to give an AI client access to.

![](img/screens/profile-editor.png)

## Before you start

You need the host name, the port and your user name on the server.
You do not need the password, because Audatty never saves it in a profile.

## The toolbar on the left

The narrow toolbar at the left edge of the main window holds the commands that you use while you build the tree.
Point at a button to see its name and shortcut.

![](img/toolbar-connections.svg)

| Button | What it does | When it is unavailable |
|---|---|---|
| **Connections** | Shows or hides the tree | |
| **Session Overview** | Shows previews of all open sessions | |
| **Compact Mode** | Hides the panels around the terminal | |
| **New Connection** | Connects once, without saving a profile | |
| **Find Saved Connections** | Finds a saved profile by name, host or tag | |
| **Add Profile** | Creates a profile in the selected group | The selection cannot take a new profile, such as a read-only source |
| **Add Group** | Creates a group in the selected group | The selection cannot take a new group |
| **Duplicate** | Copies the selected profile or group | Nothing that can be copied is selected |
| **Move Up**, **Move Down** | Change the position within the group | The item is already first or last |
| **Remove…** | Deletes the selected profile or group after a question | Nothing that can be removed is selected |

The editor of a profile has its own buttons.
**Open Session**, at the top, connects with the profile.
**Save All** and **Revert All**, at the bottom, apply to the changes on all its pages at once.

## Steps

1. Select the group that the profile belongs to.
2. Choose {menu:connection.add-profile}.
   A new profile appears in the group, and its editor opens.
3. On the **Connection** page, enter **Name**, **Host**, **Port** and **Username**.
4. On the **Authentication** page, choose how you sign in, or keep the inherited method.
5. Change the other pages only where this server needs something different from its group.
6. Select **Save All**.
   The profile keeps your changes.
7. Select **Open Session** to test it.

To change a profile later, select it and choose {menu:connection.edit-profile}.
To save a connection that you opened with **New Connection**, right-click its row and choose **Save as Profile…**.

## Result

The profile is in the tree and opens with Enter or a double-click.

## If it fails

- **Save All stays unavailable.** Nothing has changed, or a field shows an error that you must correct.
- **You want to undo your edits.** Select **Revert All**, which reloads the saved values.
- **The fields are read-only.** The profile comes from OpenSSH or a file inventory.
  See {topic:conn.openssh} or {topic:conn.file-inventory}.
- **A message says that the change was not saved.** See {topic:trouble.saving}.

Removing a profile with {menu:connection.remove-profile} cannot be undone.

## Related topics

- {topic:conn.inheritance}
- {topic:trust.authentication}
- {topic:settings.profile}
- {topic:session.lifecycle}
