# Connection Probes

A probe runs one fixed, read-only command on a server over a separate connection, without using your terminal.

![](img/screens/connection-probes.png)

## Open it

Show a session or select a profile, and choose {menu:probes.connection}.

## Controls

| Probe | What it reads |
|---|---|
| **Current user** | The account name |
| **Default working directory** | The starting folder |
| **Operating system** | The system name |
| **Kernel version** | The kernel release |
| **SSH service state** | Whether the SSH service is active |
| **Linux load average** | The load figures |

Select **Run selected probe** to start, and **Cancel probe** to stop.
**Compare with Another Target…** compares the result with a recent one from another server.

## Defaults and limits

- The window shows the facts with the time that they were observed, so an old result is not current.
- The server can report anything, so treat results as information.
- Some probes work only on Linux with systemd.

## Related topics

- {topic:probe.canary}
- {topic:trouble.network}
