# A tunnel does not start

A forwarding rule cannot open its listener, or connections through it fail.

## Message

A window with **Port Forwarding Failure** in its title names the rule that could not start, or **Tunnel Overview** shows **Failed**.

## Likely causes

- Another program already listens on the listen port.
- The SSH server does not allow forwarding.
- For a Remote rule, the server does not allow the listen address.
- The destination cannot be reached from the far side.

## Checks

1. Open {menu:tunnels.overview} and look at the state of the tunnel.
2. Check the listen port of the rule, and choose a free one if needed.
3. Check the destination from the machine that makes the connection: the server for Local rules, your computer for Remote rules.
4. Look for the reason in the application log.
5. Reconnect the session.

## When to contact the administrator

- The server refuses forwarding.
- A Remote listener must be reachable from other machines.

## Related topics

- {topic:net.forwarding}
- {topic:net.overview}
- {topic:trouble.log}
