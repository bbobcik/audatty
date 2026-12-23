# Lockout Safety Net Design

Status is implemented on 2026-12-23, with the [remaining gaps](#remaining-gaps) listed below.
The [implementation plan](../plans/2026-12-23-lockout-safety-net.md) lists the tasks.
The rollback mechanism was tried in a prototype, see [Evidence](#evidence).

## Goal

A wrong line in `sshd_config` or one firewall rule can lock an operator out of a server.
The current session often stays open, so the mistake shows only at the next login.

The safety net saves the current state on the server and starts a countdown there.
The server restores that state by itself, unless a new SSH login confirms the change in time.
This holds when the connection, the computer or Audatty fails.

## Scope

The first version protects:

- the SSH server configuration, in `/etc/ssh/sshd_config` and `/etc/ssh/sshd_config.d`,
- the firewall, managed by ufw, firewalld or nftables.

It supports servers that run systemd or OpenRC.

These stay outside the first version:

- network addresses, routes and DNS,
- files and reload commands that the operator chooses freely,
- `authorized_keys`, PAM, sudoers, SELinux ports and host keys,
- several servers at once, and MCP access,
- extending a running countdown.

The operator makes the change with any tool.
Audatty neither writes nor judges the change.

## Workflow

1. The operator chooses **Lockout Safety Net…** for a connected session.
2. They choose **SSH server** or **Firewall**, and 5, 10, 15 or 30 minutes, with 10 as the default.
   For the SSH server they can also enter the port that will apply after the change.
3. Audatty shows what is saved, what a restore does and the complete command.
4. The operator sends the command to the terminal, where `sudo` asks as usual.
5. Audatty opens a new login and reads the state from the server.
   Only then does it show **Armed**, with the time left.
6. The operator makes the change in the terminal.
7. **Test Login** opens another new login, as often as needed.
8. **Keep Change** opens a new login and confirms the change through it.
   **Restore Now** restores the saved state without waiting.

If nobody selects **Keep Change**, the server restores the saved state when the time is up.
A successful test alone never keeps a change.

### Why step 5 comes first

The first login proves three things while nothing has changed yet.

- A new login works at all with this account and can run a command.
- The command reached the server that Audatty is connected to, and not another host after a nested `ssh` or a container.
- The countdown runs.

If this login fails, Audatty tells the operator not to change anything.
The countdown then restores a state that is still the same.

## On the server

### Files

Each safety net has a random 128-bit ID and its own folder.

| Path in `/var/lib/audatty-guard` | Owner and mode | Content |
|---|---|---|
| `active` | root, 0644 | The ID of the running safety net |
| `ID/before/` | root, 0700 | The saved state |
| `ID/rejected/` | root, 0700 | The changed files that a restore replaced |
| `ID/restore.sh` | root, 0700 | Restores the saved state, and also works by hand |
| `ID/status` | root, 0644 | State, reason, deadline and boot ID |
| `ID/link/` | login account, 0700 | One file whose name is the current claim |

The ID is not a secret.
Only the login account and root can change `link`.

A server has at most one running safety net.
A new one removes finished ones except for the last three.

### Runner

A small POSIX shell program runs as root and waits for a claim or the deadline.

- On systemd it runs as a transient service with `systemd-run` and `Restart=on-failure`.
- On OpenRC it runs detached with `setsid`.

It writes `armed` to `status` itself, so that state means that the runner is running.
The deadline uses the uptime of the server, so a changed clock has no effect.
It is stored once, so a restarted runner keeps the first deadline.

### Claims

The file in `link` starts as `pending`.
**Keep Change** renames it to `kept`, and **Restore Now** renames it to `restore`.
The runner renames it to `restoring` before it changes anything.

A rename succeeds for only one side.
A confirmation at the last second therefore either wins completely or is refused, and Audatty reports which.

The confirmation needs no root rights, because the login account owns `link`.
It can arrive only through a login that works, which is the condition that it confirms.

The runner works as root in a folder that another account controls.
It therefore reads no content from `link`, follows no links there and renames with `mv -T`.
It writes results only to `status`.

### Restore

1. Copy the changed files to `rejected`, so that the operator's work is not lost.
2. Put back the saved files, including owner, mode and SELinux label, and remove files that were added.
3. Check the restored state and load it.
4. Write `restored`, or `failed` with a reason, to `status`.

## SSH server

The command refuses to start the safety net when `sshd -t` already fails, because a restore would then not help.
It finds the unit on the server, `ssh` or `sshd`, and whether `ssh.socket` accepts the connections.
A platform tag is not needed.

A restore restarts the service instead of reloading it, because the change may have stopped it.
With `ssh.socket` it reloads the systemd units and restarts the socket, because the socket holds the port.

An `Include` of files outside the two protected paths is shown in the review as not protected.

When the port changes, a new login uses the new port and accepts only the host key of the current session.
Audatty adds no host key and does not change the profile.
After **Keep Change** it reminds the operator to change the port in the profile.

The account must stay the same.
To turn off root login, connect with the other account first and start the safety net there.

## Firewall

The operator chooses among the managers that are installed, and the review shows which one is active.
Starting from an inactive firewall is supported, because turning one on is a common way to lose access.

| Manager | Saved | Restore |
|---|---|---|
| ufw | `/etc/ufw`, `/etc/default/ufw` and whether it is active | Files, then enable or disable |
| firewalld | `/etc/firewalld` and whether it runs | Files, then a complete reload, or stop |
| nftables | The complete ruleset and its configuration file | One transaction that replaces the ruleset |

The command refuses to start in these cases:

- **firewalld has runtime rules that are not permanent.**
  A restore would drop them, and one of them may be what allows SSH.
- **The nftables ruleset cannot be loaded again.**
  This is checked with `nft -c`, and rulesets with `xt` extensions from iptables are refused.
- **Only the older iptables tools manage the rules.**

Restoring nftables also removes rules that other programs, such as Docker or fail2ban, added after the start.
The review says so when it finds tables of such programs.

## New logins

Every check opens its own TCP connection and signs in again, with the same route and account as the session.
An existing connection proves nothing, because firewalls usually let it continue.

- The host key must match the verified key of the session.
  A changed key fails the check and is never offered for acceptance.
- A login that asks for a password or a code asks each time.
  The window shows the time left meanwhile.
- Audatty checks once after starting, on each button and once after the deadline.
  It does not poll, because repeated logins can trigger a block.

A test proves access from this computer over this route, for this account.
It says nothing about other people or networks, and the window states this.

## States

| Shown | Meaning | What the operator can do |
|---|---|---|
| **Not confirmed** | The command was sent, but no login has read the state | Change nothing, check the terminal, check again |
| **Armed** | The countdown runs | Change, test, keep or restore |
| **Login works** | The last test succeeded, and the countdown still runs | Keep or restore |
| **Login failed** | The last test failed, and the countdown still runs | Correct the change or let it restore |
| **Kept** | The change stays | Nothing |
| **Restored** | The saved state is back | Look at `rejected` |
| **Restore failed** | The server could not load the saved state | Run `restore.sh` by hand, on the console if needed |
| **Interrupted** | The server restarted, so the countdown is gone | Test a login, and run `restore.sh` by hand if needed |
| **Unknown** | The state could not be read | Check again |

A lost connection during **Keep Change** gives **Unknown**, never **Kept**.
The next login reads the real state.

The terminal shows a badge with the time left, next to the environment badge.
Closing the window, the session or Audatty does not stop the countdown, and Audatty says so before it closes.
Audatty stores nothing locally, because the next login finds the running safety net through `active`.

## Limits

- A restart of the server ends the countdown.
  The saved state and `restore.sh` stay on the server.
- A full disk, a crash or a read-only file system can prevent a restore.
- On OpenRC nothing starts the runner again if it is killed.
- A console or rescue access remains the last resort, and the review shows the `restore.sh` command to write down.

## Diagnostics

Each failure has a typed reason and one recovery text, which the window and the application log share.

| Reason | When |
|---|---|
| `GUARD_LOGIN_FAILED` | A new login did not succeed |
| `GUARD_NOT_FOUND` | The login works, but this server has no such safety net |
| `GUARD_ALREADY_ACTIVE` | Another safety net runs on the server |
| `GUARD_UNSUPPORTED` | The service manager or the firewall is not supported |
| `GUARD_BASELINE_INVALID` | The current state could not be loaded again |
| `GUARD_RULES_NOT_PERMANENT` | firewalld has runtime rules that a restore would drop |
| `GUARD_TOO_LATE` | The restore began before the confirmation |
| `GUARD_RESTORE_FAILED` | The server reported a failed restore |
| `GUARD_INTERRUPTED` | The boot ID changed |

Logs contain the ID, the reason and the kind of change.
They contain no configuration, rules, command text or output.

## Structure

- `ssh` opens the new logins and maps the answers of the server to typed states.
  It extends the existing no-PTY connection to reviewed routes and to a pinned host key on another port.
- `app` holds the server scripts as resources, prepares the command, and owns the window, the badge and the diagnostics.
- The command goes through paste inspection, and the production paste policy applies unchanged.
- An architecture decision record covers the claim protocol and the root runner.

## Evidence

A prototype ran on 2026-12-23 in throwaway containers without a network.

| Check | Environment | Result |
|---|---|---|
| A changed port makes port 22 silent, and the restore brings it back | Alpine 3.20 with `sshd` | Passed |
| An invalid file with no running `sshd` is restored | Alpine 3.20 with `sshd` | Passed |
| The login account confirms without root and cannot read the saved state | Alpine 3.20 | Passed |
| **Restore Now** works before the deadline | Alpine 3.20 | Passed |
| 300 simultaneous claims have exactly one winner | Alpine 3.20 | Passed |
| A `setsid` process dies when its systemd unit ends | AlmaLinux 9, systemd 252 | Confirmed, so systemd needs its own service |
| The transient service survives the end of the unit that started it | AlmaLinux 9, systemd 252 | Passed |
| A killed runner starts again and keeps the first deadline | AlmaLinux 9, systemd 252 | Passed |

The Alpine check read the SSH banner, because the image has no SSH client, so no login was made.
OpenRC itself, `ssh.socket`, SELinux labels, `mv -T` against hostile links and all firewall managers are not tested.

## Tests

- Unit tests cover the state mapping, the reasons, the countdown and the prepared command for each choice.
- Container tests run the scripts against a real `sshd` with new logins from Audatty, on Alpine and on a systemd distribution.
  They cover a kept change, a missed deadline, a lost client, a changed port, a changed host key and an invalid file.
- Firewall tests run in a container that may change only its own network rules, and include a rule that blocks SSH.
- A hostile `link` folder with symbolic links must not change any file outside it.
- Dialog tests run on an isolated display, and compare the text shown with the log entry.

## Documentation

- A new help topic, linked from the topics on key enrollment, host keys and unreachable servers.
- The menu entry and shortcuts in the help reference.
- A new wishlist item and roadmap entry, because neither covers this feature yet.

## Remaining gaps

The implementation differs from this design in these points.

- The window offers every kind of change.
  It does not detect which firewall managers are installed or active, and the command refuses one that is missing.
- The command names what is not protected in the terminal, not in the review before sending.
  This covers included files, socket drop-ins and rules of Docker, fail2ban, Kubernetes and other programs.
- firewalld is covered on systemd servers only, because Alpine 3.20 has no firewalld package.
- A session over a reviewed route makes no check on its own, neither after starting nor after the deadline.
  The route review would take the keyboard while `sudo` may be asking for a password.
- A running safety net is found again with **Find Running…**, not by itself.
- SELinux labels and real hardware are not tested.
- No test measures that a restore of nftables leaves no moment without rules.
- The script cases in `GuardScriptTest` need a disposable Linux container, so a build on Windows skips them.

## Delivery order

1. Server scripts and claim protocol for the SSH server, with container tests.
2. New logins over routes and with a changed port.
3. Window, badge, diagnostics and help.
4. Firewall managers, one at a time, each only after its container test passes.

The first three steps are useful without the fourth.
