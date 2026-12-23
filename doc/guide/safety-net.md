[Audatty](../../README.md) / [Guides](README.md)

# Protect a remote SSH or firewall change

A working shell proves that you connected earlier.
Before you close it, test whether you can still sign in under the new rules.

The **Lockout Safety Net** gives you a limited time to make and confirm a change.
The server runs the countdown, so losing your connection leaves the recovery attempt scheduled.

## Before you start

Use a saved profile on a Linux server with systemd or OpenRC.
You need root access, directly or through `sudo` or `doas`.
Arrange console or rescue access first.
A reboot ends the countdown, and a full disk or read-only filesystem can prevent recovery.

## Protect the settings you plan to change

| Selection | What the server saves |
| --- | --- |
| SSH server | `sshd_config` and `sshd_config.d` |
| nftables | Loaded ruleset and configuration files |
| ufw | Configuration and active state |
| firewalld | Configuration and running state, on systemd only |

Review the exclusions shown in the terminal.
For example, restoring nftables can remove rules that Docker or fail2ban added after the countdown started.
Restoring firewalld can disconnect active sessions.

## Test a new login

1. Choose **Session → Lockout Safety Net…**.
   Select what to protect and how long to wait.
   If you’re changing the SSH port, enter the new port for the test.
2. Review the plan and keep the manual restore command somewhere you can reach from the rescue console.
3. Select **Send to Terminal** and complete any privilege prompt.
   Wait for **Armed** before making any change.
   If you connected through a jump server, select **Test Login** and review the route to confirm the countdown.
4. Make the planned change, then select **Test Login** again.
   A successful test covers only this account, computer and route.
5. Select **Keep Change** to accept the result or **Restore Now** to undo it.
   A successful test alone leaves the countdown running.

![Keep Change confirms your new settings. If time runs out first, the server attempts to restore what it saved.](safety-net.svg)

## Recover after a disconnect

If you can reconnect, open **Lockout Safety Net…** and select **Find Running…**.
Otherwise, let the deadline pass and try the original connection again.
If access still fails, use the console or rescue access to inspect the server and run the saved restore command if needed.
