# Local, remote and dynamic forwarding

A forwarding rule carries other network connections through your SSH session.

## Why it matters

Services such as databases and administration pages are often closed to the network and open only to the server.

Typical uses are:

- a database tool on your computer that works with a database behind the server,
- a web page that is visible only inside the network of the server,
- a service on your computer that the server must call.

![](img/forwarding-kinds.svg)

## Choose a type

| Type | Where clients connect | Where the connection goes |
|---|---|---|
| **Local** | The listen address on your computer | A fixed destination that the SSH server can reach |
| **Remote** | The listen address on the SSH server | A fixed destination that your computer can reach |
| **Dynamic SOCKS** | A SOCKS proxy on your computer | The destination that each client requests, reached from the SSH server |

## Read the rule form

Rules belong to a saved profile.
Open its **SSH** page and choose **Add Rule…**, or select a rule and choose **Edit Rule…**.

![](img/forwarding-rule.svg)

1. **Type** decides which side listens.
2. **Listen host** and **Listen port** are the address that clients connect to.
   Keep `127.0.0.1` unless other computers must use the tunnel.
3. **Destination host** and **Destination port** are where the connection ends.
   They are hidden for Dynamic SOCKS, because each client names its own destination.
4. **If rule cannot start** decides whether the session still opens when the listener fails.

An enabled rule starts when you open an SSH session with the profile and stops when that session closes.

## Limits

- The SSH server can refuse forwarding.
- For a Remote rule, the server also decides who can reach its listener.
- Traffic between the far end of the tunnel and the destination is outside SSH, so it is only as protected as that service makes it.

## Related topics

- {topic:net.overview}
- {topic:start.first-connection}
