# The server cannot be reached

The connection stops before you are asked to sign in.

## Message

A window with **Network Failure** in its title reports that the host name could not be resolved, or that the connection could not be opened or timed out.

## Likely causes

| Symptom | Usual cause |
|---|---|
| The name cannot be resolved | A spelling mistake, or DNS or VPN that is not available |
| Refused at once | No SSH server listens on that port |
| Timed out | A firewall, a wrong address or a server that is down |
| It works in another client | An OpenSSH rule or a proxy that Audatty does not apply |

## Checks

1. Check **Host** and **Port** in the profile.
2. Check that your VPN or network is connected.
3. Look for the reason in the application log, see {topic:trouble.log}.
4. Try **Reconnect** after you correct the cause.

## After a change on the server

Before you change the SSH server, start the lockout safety net, so that the server can undo the change.
See {topic:trust.safety-net}.

## When to contact the administrator

- The name and port are right, and the server still does not answer.
- The server can be reached only through a bastion that you do not know.

## Related topics

- {topic:conn.routes}
- {topic:probe.connection}
- {topic:session.lifecycle}
- {topic:trust.safety-net}
