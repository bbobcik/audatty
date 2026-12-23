# Change SSH or firewall settings without locking yourself out

The lockout safety net lets the server undo a change to its SSH server or firewall when you cannot confirm it in time.

## When to use it

Use it before you change `sshd_config`, the SSH port, the allowed accounts or the firewall rules on a server that you reach only over SSH.

## Before you start

You need:

- a connected session that uses a saved profile,
- root on the server, directly or with `sudo` or `doas`,
- a Linux server with systemd or OpenRC,
- the console or rescue access of the server, as the last resort.

## Steps

1. Choose {menu:session.safety-net}.
2. Choose what to protect and how long the server waits.
   For the SSH server, enter the port after the change if you are going to change it.
3. Read the review, and write down the command that restores by hand.
4. Select **Send to Terminal**, and enter your password when `sudo` or `doas` asks.
5. Wait until the window shows **Armed**.
   Do not change anything before that.
6. Make your change in the terminal.
7. Select **Test Login** as often as you need.
8. Select **Keep Change**, or **Restore Now**.

### Find a running safety net

The countdown runs on the server.
It goes on when you close the window, the session or Audatty.
To return to it, connect again, choose {menu:session.safety-net} and select **Find Running…**.
One server runs only one safety net at a time.

## Result

Without **Keep Change**, the server puts back what it saved when the time is up.

| Protect | Saved | Restore |
| --- | --- | --- |
| SSH server | `sshd_config` and `sshd_config.d` | The files, then a restart of the SSH server |
| nftables | The loaded ruleset and its configuration files | The files, then the ruleset in one step |
| ufw | `/etc/ufw`, `/etc/default/ufw` and whether ufw is active | The files, then ufw on or off as before |
| firewalld | `/etc/firewalld` and whether firewalld runs | The files, then a complete reload, or a stop |
A successful test alone never keeps a change.

The window shows one of these states, and the badge beside the environment shows the time left:

- **Not confirmed**: no login has read the countdown yet, so change nothing.
- **Armed**: the countdown runs.
- **Login works** and **Login failed**: the result of your last test.
- **Kept**: the change stays.
- **Restored**: the saved state is back, and the replaced files are in the folder `rejected` of this safety net.
- **Restore failed**: run the command that restores by hand, on the console if needed.
- **Interrupted**: the server restarted, so the countdown is gone.
- **Unknown**: the server could not be asked, so check again.

Audatty logs in once after the start, once for each button and once after the deadline.
Each login signs in as the profile does, and accepts only the host key of the session.

For a session over an SSH route, each login shows the route again, with the hops of the session filled in.
Every bastion must match its saved host pin.
Audatty then makes no login on its own, so select **Test Login** after the command has run.
Audatty remembers the key file paths until the countdown ends, and keeps no passphrase.

## If it fails

- **The window stays Not confirmed.** Read the terminal, check that `sudo` accepted the password, then select **Test Login**.
- **A login does not succeed.** Change nothing more until one works, or let the server restore the saved state.
- **A test proves less than you need.** It covers this computer, this route and this account only.
- **The server cannot restore.** A full disk, a crash or a read-only file system can prevent it, and a restart ends the countdown.
  The saved files and the restore command stay on the server.
- **The countdown is killed on OpenRC.** Nothing starts it again.
- **A change stays after a restore.** Only what the table above names is saved.
  After you send the command, read the terminal: it names what is not protected.
- **The command refuses nftables.** Rules that only the older iptables tools manage, and rules with iptables extensions, cannot be restored.
- **The command refuses ufw.** A ufw rule file has an error, so a restore could not load it.
  Correct the file and make sure that `sudo ufw reload` succeeds.
- **The command refuses firewalld.** firewalld has rules that are not permanent, and a restore would drop them.
  Keep them with `sudo firewall-cmd --runtime-to-permanent`, or drop them with `sudo firewall-cmd --reload`.
  firewalld is covered on servers with systemd only.
- **Connections end after a firewalld restore.** A complete reload can end open connections.
  Connect again.
- **Docker, fail2ban or Kubernetes rules are gone after a restore.** A restore of nftables removes the rules that these programs added after the start.
  Restart the program to add them again.

## Related topics

- {topic:trust.key-enrollment}
- {topic:trust.host-keys}
- {topic:trouble.network}
