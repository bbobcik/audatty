# Connect, disconnect, reconnect and close

A session is one connection with its terminal, and it stays in the tree until you close it.

## Why it matters

Networks drop, computers sleep, and closing the wrong thing loses the text on the screen.

Know these differences when you:

- finish work but still need the output,
- recover after the network or the VPN was interrupted,
- are about to close a session in which a program is still running.

![](img/session-states.svg)

## Commands

| Command | Effect | Asks first |
|---|---|---|
| {menu:connection.reconnect} | Connects a disconnected or failed session again | No |
| {menu:connection.disconnect} | Ends the remote shell and keeps the terminal text | Yes |
| {menu:session.close} | Removes the session and its terminal text | Yes, while connected |
| {menu:application.exit} | Closes all sessions and Audatty | Yes, while sessions or transfers are active |

Disconnecting ends the remote shell, and programs that run in it may stop.
Exiting cancels active SFTP transfers and waits for the sessions to close.
If that takes more than 15 seconds, a message appears, and **Retry** keeps waiting.

## After a failed connection

A window shows the reason, and its **Help** button opens the topic for that kind of failure.
**Retry** or **Reconnect** uses the current profile and asks for credentials again.
If the destination of the profile changed, a new session replaces the failed one.
A connection through a route must be reviewed again.

## After the computer sleeps

Audatty closes SSH connections when the computer goes to sleep.
The setting **After system sleep** on the **System** page decides whether it reconnects.
Automatic reconnect works only with a private key that needs no passphrase and a direct connection.

## Related topics

- {topic:session.toolbar}
- {topic:trouble.network}
- {topic:session.keepalive}
- {topic:settings.system}
