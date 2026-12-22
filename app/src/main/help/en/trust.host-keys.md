# Host keys, first trust and changed keys

A host key is how a server proves its identity, and Audatty checks it before it sends your password or key signature.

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
Choose {menu:trust.host-pins} to list the saved addresses and fingerprints.
If the file cannot be read, or has conflicting entries, Audatty blocks connections until the file is repaired or restored.

## Related topics

- {topic:trouble.host-key}
- {topic:start.first-connection}
- {topic:conn.routes}
