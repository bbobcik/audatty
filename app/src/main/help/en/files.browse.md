# Browse with SFTP

SFTP shows the files of the server beside your local files or beside another server.

## When to use it

Copying files with commands means typing paths from memory and reading long listings.

Use SFTP to:

- download a log to read on your computer,
- upload a configuration file to the right folder,
- compare the folders of two servers side by side.

![](img/screens/sftp.png)

## Open it

Show a connected session and choose {menu:session.sftp}, or press {key:session.sftp}.

## Controls

| Control | What it does |
|---|---|
| Path field, up, refresh | Moves to a folder or reads it again |
| **Filter** | Lists only names that match |
| **Back**, **Forward** | Follows the folders that you visited |
| **Bookmarks** | Saves one folder, or both folders as a pair |
| **Link browsing** | Follows the same relative path in the other pane |
| **Protocol…** | Shows the SFTP version and extensions of the server |
| **Actions** | Changes remote files, see {topic:files.manage} |
| **Copy →**, **← Copy** | Copies the selection to the other pane, see {topic:files.copy} |
| **Close SFTP** | Closes the view |

The SFTP button switches between a see-through view over the terminal and a separate window.

## Defaults and limits

- SFTP needs a direct, verified SSH session, not a connection through a route.
  If the saved destination changed since you connected, reconnect first.
- It opens its own connection with the sign-in of the profile.
- The default order puts readable files first.
  Select a column heading to sort differently.
- Each saved profile and your computer reopen in the folder that you last used.
- **Permissions** highlights files that your account seems unable to open.
- A circle beside a date marks a change in the last hour, and a half-circle marks one in the last 24 hours.

## Related topics

- {topic:files.copy}
- {topic:files.manage}
- {topic:trouble.sftp}
