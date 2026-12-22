# Keepalive, anti-idle and shell timeout

Three different things can end an idle session, and Audatty treats each one separately.

## Why it matters

A session that ends while you read or step away loses the state of your shell.
What helps depends on who ends it.

Look here when:

- a firewall or VPN drops quiet connections,
- the server ends an idle shell,
- you need a shell to wait during a long review, and your rules allow it.

## SSH keepalive

Keepalive sends an SSH message that the shell never sees.
It helps with network devices that drop quiet connections.
The default is every 240 minutes, and **Use custom SSH keepalive interval** on a profile's **SSH** page changes it.

## Shell timeout

A server can end a shell that has been idle, for example with the Bash variable `TMOUT`.
On the **Shell Timeout** page you choose where Audatty learns the time limit: **From shell**, or a **Fixed estimate** that you enter.
The session title and its row in the tree then show a countdown when expiry is near, by default 120 seconds before.

Choose {menu:shell.hold} to ask the shell to wait.
It needs the shell timeout snippet, which you set up with **Set Up Shell Timeout** in {topic:input.snippets}.
By default the hold lasts 900 seconds or until you press Enter.

**Automatic hold** is **Off** by default.
**On Display Sleep** holds when the screen turns off, and **When Unattended** holds in the last ten seconds if you have not typed since the warning.

A hold keeps a shell open longer than the server's policy intends, so use it only where your rules allow it.

## Anti-idle text

Older profiles can send a fixed text at intervals.
Use **Shell Timeout** for new settings, and never put a secret in that text.

## Related topics

- {topic:session.lifecycle}
- {topic:input.snippets}
- {topic:settings.profile}
