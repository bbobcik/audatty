# Named Tunnels

A named tunnel runs one forwarding rule of a profile in its own connection, without a terminal.

## When to use it

Sometimes you need a tunnel but no shell, and a tunnel tied to a terminal ends when you close it.

Use a named tunnel to:

- keep a database or web console reachable while you work in other programs,
- run a tunnel that is not ended by closing a session.

![](img/screens/named-tunnels.png)

## Open it

Choose {menu:tunnels.named}.

Each rule and tunnel starts with the profile name.
When two profiles share a name, the group or address is added.

## Controls

| Control | What it does |
|---|---|
| **Rule** | Lists the enabled forwarding rules of saved profiles |
| **Review and Start** | Shows the tunnel, then starts it |
| **Stop Selected** | Stops the tunnel and its connections, after asking |
| **Open Web Endpoint…** | Opens a ready local tunnel in your browser over HTTP or HTTPS |

## Defaults and limits

- The list is empty until a profile has an enabled rule.
- A tunnel is ready only when the window says so.
- Closing Audatty stops all tunnels.
- Check the address in the confirmation before you open it in the browser.

## Related topics

- {topic:net.forwarding}
- {topic:net.overview}
- {topic:trouble.forwarding}
