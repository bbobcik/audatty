# What an AI client can see and do

Audatty can let an AI client on your computer read about your sessions and act in them, within limits that you set.

AI access is off until you turn it on, and each profile is hidden until you give it access.

## Why it matters

An AI assistant can help with a problem only when it can see it, but free access to your servers is a risk.
These levels let you choose how much it gets for each server.

For example, you can:

- let an assistant explain output that you share with it,
- let it collect facts with read-only probes,
- let it propose commands that run only after you approve them.

![](img/ai-access.svg)

## Access levels of a profile

| **MCP access** | The client can |
|---|---|
| **Off** | Not see the profile or its sessions |
| **Read Only** | Read redacted profile and session information |
| **Control And Probes** | Also send input and commands, manage sessions and run read-only probes, after control is granted |
| **Reviewed commands and probes** | Also propose commands, which run only after you submit them |

## What a client never gets

Passwords, private key paths, the raw terminal contents, raw probe output and the scrollback are not exposed.
A client sees command output only when you share an excerpt.

## Risk

With **Control And Probes**, a client that holds control can run commands on the server as your account.
Text from a server can try to steer an AI client.
Use **Reviewed commands and probes** where a person must approve each command.

The endpoint listens only on your own computer.

## Related topics

- {topic:ai.enable}
- {topic:ai.control}
- {topic:ai.status}
