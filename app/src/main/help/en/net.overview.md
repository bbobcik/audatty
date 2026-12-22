# Tunnel Overview

Tunnel Overview lists the tunnels of all open connections, shows who uses them, and lets you turn each one off and on.

## When to use it

A tunnel is invisible, so it is easy to forget one or not to know why a program cannot connect.

Use the overview to:

- see which tunnels are open and where they lead,
- check whether a program is connected and data flows,
- turn a tunnel off for a while without changing the saved rule.

![](img/screens/tunnel-overview.png)

## Open it

Choose {menu:tunnels.overview}.
You can keep the window open while you work, and it refreshes itself twice a second.

## Controls

The figures at the top are totals for all listed tunnels.

| Column | Meaning |
|---|---|
| **Name** | The name of the forwarding rule |
| **Mode** | `LOCAL`, `REMOTE` or `DYNAMIC`, as explained in {topic:net.forwarding} |
| **Source** | The address that clients connect to, on your computer (Local) or on the SSH server (Remote) |
| **Target** | Where the connection ends, or **Per SOCKS request** when each client chooses |
| **Connected clients** | Connections that use the tunnel now |
| **Source → target** | Data sent by the clients |
| **Target → source** | Data returned to the clients |
| **Enabled** | The state of the tunnel |

Select a column heading to sort by it.
Select a row to use these buttons, which are also in its context menu:

- **Disable** stops the tunnel.
  If clients are connected, Audatty asks first, because their connections end at once.
- **Enable** starts a disabled tunnel again.
- **Go to session** shows the session that owns the tunnel and closes this window.
  It is not available for a named tunnel, which has no session.

## Defaults and limits

- Only tunnels of open connections are listed.
- **Disable** applies to the current connection.
  The saved rule does not change, so the tunnel starts again with the next connection.
- If a tunnel cannot start, check that its listen port is free and that the SSH server permits forwarding.
- If a tunnel cannot stop, its state is **Failed**.
  Close the connection that owns it to release the tunnel.

## Related topics

- {topic:net.forwarding}
