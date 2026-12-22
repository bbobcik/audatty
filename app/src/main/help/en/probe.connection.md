# Connection Probes

A probe runs one fixed, read-only check on a server and shows the fact that came back.

## Why probes

To check a server you usually open a shell, type a command and read the output.
On the wrong server or with a slip of the keyboard, that can change something.

A probe lets you:

- check a fact without a terminal, where nothing that you type reaches the server,
- check the same thing in the same way on another server,
- see what changed since your last check,
- compare two servers that should behave alike.

## Open it

Select a saved profile or one of its sessions, and choose {menu:probes.connection}.
No open session is needed, because the probe makes its own connection and may ask you to sign in.

![](img/screens/connection-probes.png)

## The probes

| Probe | Command on the server | Fact | Answers the question |
|---|---|---|---|
| **Current user** | `whoami` | `account` | Which account does this sign-in give me? |
| **Default working directory** | `pwd` | `path` | Where does a session of this account start? |
| **Operating system** | `uname -s` | `system` | Is this the system that I expect? |
| **Kernel version** | `uname -r` | `version` | Did the reboot bring up the new kernel? |
| **SSH service state** | `systemctl is-active ssh.service sshd.service` | `state` | Does the service still run after a change? |
| **Linux load average** | `cat /proc/loadavg` | `load` | Is the machine busy? |
| **Distribution release** | `cat /etc/os-release` | `release` | Which distribution and version does it run? |

You cannot add or change commands.
The commands run without a terminal (no PTY), so shell prompts and aliases do not take part.
**SSH service state** needs systemd.
Distributions name the SSH service `ssh.service` or `sshd.service`, so the probe asks for both and reports `active` if either runs.
A server that has neither can also show `inactive`, and with a recent systemd the probe then reports a failed check.
**Distribution release** keeps only the `ID` and `VERSION_ID` fields of the file, such as `rocky 9.4`.
RHEL 6 and other old releases have no `/etc/os-release`, so the check fails there.

## Controls

| Control | What it does |
|---|---|
| Probe list | Chooses the check |
| **Run selected probe** | Connects and runs it |
| **Cancel probe** | Stops a running check |
| **Compare with Another Target…** | Puts your result next to a result from another server |

## Reading a result

The result names the target, the probe and the time in UTC, then:

| Line | Meaning |
|---|---|
| **Outcome SUCCEEDED** | The command ended with exit code 0 and gave a value in the expected form |
| **Outcome FAILED** | The command ended with another exit code |
| **Outcome UNKNOWN** | No usable answer: no exit code, too much output or an unexpected form |
| **Outcome TIMED_OUT** | No answer within 5 seconds |
| **Facts** | The value, for example `{state=active}` |

Audatty keeps the fact and discards the output of the command.
A stopped SSH service answers `inactive` with a failure code.
The status line then says **Observed**, because that is a real answer and not a fault of the probe.

## See what changed

Run the same probe again on the same target.
The result adds the previous value and says whether the facts differ.
For example, you check a service, restart it and check again:

![](img/screens/probe-previous.png)

## Compare two servers

1. Run a probe on the first server and close the window.
2. Run the same probe on the second server.
3. Select **Compare with Another Target…**.
4. Choose the earlier observation and select **Compare**.

![](img/screens/probe-compare.png)

**Observed facts match** or **Observed facts differ** compares the facts only, not the times.
**Comparison unknown** means that one side has no reliable fact.
The button stays gray until another server has a result for the same probe.

## Defaults and limits

- A probe stops after 5 seconds.
- Audatty keeps results in memory for 15 minutes, up to 64 results and 64 KiB, and drops them when it closes.
- Linux load average gives three load values for 1, 5 and 15 minutes, then running and total processes and the last process ID.

## Related topics

- {topic:probe.canary}
- {topic:session.inspector}
