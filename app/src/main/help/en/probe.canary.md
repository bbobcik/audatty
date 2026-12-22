# Canary Probes

A canary run checks one server first, and checks the others only after you accept that result.

## When to use it

When you check several servers after a change, a mistake on the first one should stop you before the others.
A canary is the server that you try first, so that a problem shows where it costs the least.

Use a canary run to:

- verify an SSH or operating system upgrade on a test server before the production servers,
- confirm a configuration change across a small fleet, such as after a playbook run,
- collect evidence for a change record that each server was checked, in which order and with which result.

It only reads.
It does not deploy, restart or repair anything, so make the change with your own tools and use the run to check it.

![](img/canary-flow.svg)

## Before you start

You need two to four saved profiles that meet all of these:

| Requirement | Why | If it is missing |
|---|---|---|
| A user name in the profile | The run must know which account it checks | Set it on the **Connection** page |
| A host key that you accepted before | A run never accepts a new or changed key | Connect to the server once and review the key, see {topic:trust.host-keys} |
| A different host, port and account for each | Checking one destination twice proves nothing | Choose other profiles |
| A direct connection | A run does not go through a reviewed route | Check such a server with {topic:probe.connection} |

## Choose the probe

A probe passes only with positive evidence: exit code 0, no error output and a value in the expected form.
Two probes are stricter.

| Probe | Passes when |
|---|---|
| **SSH service state** | The value is `active` |
| **Current user** | The value equals the user name of the profile |
| **Default working directory**, **Operating system**, **Kernel version**, **Linux load average**, **Distribution release** | A value in the expected form comes back |

The last five show a value but do not judge it.
**Kernel version** passes on the old kernel too, so read the value of each server yourself.
The commands are listed in {topic:probe.connection}.

## Example: check SSH after an OpenSSH upgrade

You upgraded OpenSSH on a staging web server, a developer machine, a database server and a web server.
You want to know that the service runs on each, staging first.

## Steps

1. Choose {menu:probes.canary}.
2. Choose **SSH service state** in the probe list.
3. Select two to four profiles.
   Use Ctrl+click to add one, and Shift+click for a range.
4. Select **Review selected profiles**.

![](img/screens/canary-select.png)

5. Under **First profile to run**, choose the canary, here **Staging web**.
   Pick a server whose failure you can accept and that is like the others.
6. Select **Review run**.

![](img/screens/canary-first.png)

7. Read the run window before anything connects.
   It shows the command, the order of the servers and each host key fingerprint.
8. Select **Run canary**.
   You may be asked to sign in.
9. Read the canary's result, then decide.
   Select **Run remaining profiles** to continue, or **Stop**.

![](img/screens/canary-verified.png)

The canary is **VERIFIED** and the three others are still **NOT RUN**.
This pause is the point of the run: compare the value with what you expect before you go on.

## Result

The other servers are checked one at a time, in the order of the list.
The run stops at the first one that does not give positive evidence, and does not try the rest.

![](img/screens/canary-stopped.png)

Here **Staging web** and **Developer sandbox** passed.
**Orders database** answered `inactive` with exit code 3, so **Web 01** was not checked.
Start with the database: sign in another way, such as through its console, and read the service log with `journalctl -u ssh` or `journalctl -u sshd`, after the name that the server uses.
Then start a new run for the servers that are left; a run cannot continue after it stopped.

| State | Meaning | What to do |
|---|---|---|
| **VERIFIED** | Positive evidence | Nothing |
| **FAILED** | The command ran and returned a failure code | Fix the server, then run again |
| **UNKNOWN** | No reliable answer, for example a timeout or a lost connection | Do not assume success; check the network and the server |
| **NOT RUN** | No command was sent | Run it in a new run |

When all servers pass, the window says **All selected profiles verified.**

## Keep the record

The evidence area is text.
Select it, copy it with Ctrl+C and paste it into your change record before you close the window.
Audatty does not save the run, and nothing remains after you close it.

## If it fails

| What you see | Cause | Remedy |
|---|---|---|
| **Select two to four saved profiles.** | Too few or too many are selected | Select again |
| **A selected profile changed, lacks an SSH account, or has no readable pinned host key.** | A requirement in the table above is not met | Fix that profile |
| **Select distinct saved destinations with an SSH account and pinned host key.** | Two profiles lead to the same account on the same server | Remove one |
| **A reviewed profile, host key, or connection authority changed.** | Something was edited during the run | Start a new run |
| **SSH login was cancelled or the reviewed connection is unavailable.** | The sign-in was cancelled or could not be prepared | Start a new run and complete the sign-in |
| **The SSH connection or probe could not be verified.** | The connection failed, or the server showed another host key | Do not accept a new key without checking it, see {topic:trouble.host-key} |

**Stop** ends a run at any time, and so does closing the window.
A command that was already sent is then **UNKNOWN**, because it may or may not have run.

## Related topics

- {topic:probe.connection}
- {topic:trust.host-keys}
