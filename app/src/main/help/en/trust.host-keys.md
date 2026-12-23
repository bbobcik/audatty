# Host keys, first trust and changed keys

A host key is how a server proves its identity, and Audatty checks it before it sends your password or key signature.

## Why it matters

An encrypted connection protects you only when you know who is at the other end.
Without this check, a computer between you and the server could pose as it and receive what you type.

You meet host keys:

- at the first connection, when you must decide whether to trust the server,
- after a server was rebuilt and its key is different,
- when something redirects the connection to another computer.

![](img/host-key-flow.svg)

## The first connection

Audatty cannot know the key of a server that you have never visited.
It shows the key type and the SHA-256 fingerprint in **Trust SSH host key**.

![](img/screens/host-key.png)

Compare the fingerprint with one that you received in another way, for example from your administrator.
**Cancel** is the default, and closing the window leaves the server untrusted.

## Later connections

Audatty compares the key with the saved one and connects without asking when they are equal.

## A changed key

When the keys differ, Audatty shows both, stops the connection and keeps the saved key.
There is no button to accept the new key.
See {topic:trouble.host-key}.

## Saved keys

Audatty keeps the keys in the `known_hosts` file in the `.audatty` folder of your home folder.
Each line starts with the address and port, and an IPv6 address is written as `[address]:port`.
Choose {menu:trust.host-pins} to list the saved addresses and fingerprints.
If the file cannot be read, or has conflicting entries, Audatty blocks connections until the file is repaired or restored.

## Related topics

- {topic:trouble.host-key}
- {topic:start.first-connection}
- {topic:conn.routes}
- {topic:trust.safety-net}
