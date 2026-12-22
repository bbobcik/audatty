# The host key is rejected or cannot be checked

Every SSH server proves its identity with a host key.
Audatty stops the connection when it cannot confirm that key, because another computer could be posing as your server.

## Message

You see one of these:

- **Trust SSH host key**, with the text "First connection to" and the server's address.
- **SSH host key changed**, with the text "blocked because the SSH host key changed".
- **SSH Route Failure**, with the text "Verify that hop's fingerprint with your administrator before retrying".

## Likely causes

| Message | Usual cause |
|---|---|
| **Trust SSH host key** | You have not connected to this address and port before, or its saved key was removed. |
| **SSH host key changed** | The server was reinstalled or replaced, its keys were renewed, or its address now belongs to another server. Someone could also be intercepting the connection. |
| **SSH Route Failure** | A server on the route presented a key that differs from the fingerprint reviewed for it. |

You cannot tell a harmless change from an attack by looking at the message.
Only a fingerprint from a trusted source can do that.

## Checks

1. Check that the host name and port in the message are the ones you intended.
2. Note the fingerprint that the message shows.
   For a changed key, note the one under **Presented key**.
3. Get the server's current fingerprint from your administrator, by a way that does not use this connection.
4. Compare the complete fingerprints.
   If they differ, do not connect, and report it to your administrator.
5. For a first connection, select **Trust and Save** only when they are the same.
6. For a changed key that your administrator has confirmed, remove the outdated key.
   Close Audatty, open the `known_hosts` file in the `.audatty` folder of your home folder, and delete only the line that starts with this server's address and port.
7. Connect again, and compare the fingerprint once more before you select **Trust and Save**.

To see the keys that Audatty has saved, choose {menu:trust.host-pins}.

## When to contact the administrator

- The key changed and nobody told you to expect it.
- The fingerprints differ.
- The message returns after the outdated key was removed.
- The `known_hosts` file is damaged or has conflicting entries, and you have no copy that you trust.
  Audatty blocks connections until the file is repaired or restored.
- The message names a server on a route that you did not set up.

Send the server's address and both fingerprints.
Fingerprints are not secret.

## Related topics

- {topic:start.first-connection}
