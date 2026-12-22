# Connect through reviewed SSH routes

A route reaches a server through one or more bastion servers, and you review the whole path before it opens.

## When to use it

Many servers cannot be reached directly, and you must pass through a bastion server first.
Each server on the way handles your connection, so you check all of them before it opens.

Use a route for:

- a server in a private network behind a bastion,
- access rules that require you to go through a jump server,
- a path through several networks.

![](img/ssh-route.svg)

## Before you start

You need:

- A saved profile for the destination.
- For each bastion, its host, port, account and a private key file.
- The host key fingerprint of every server on the path.
  Each server must already have a saved host key that matches.

## Steps

1. Select the profile and open the page with its **Open via Route…** button.
2. Select **Open via Route…**.
3. Enter a **Route name**.
4. Select **Add Bastion** for each server on the way, in connection order, and fill in its row.
5. Enter the **Destination host fingerprint**.
6. Select **Review Path**.
   The review lists every server in the order of connection.
7. Check each address and fingerprint.
8. Select **Open Route**.
   The terminal opens on the destination.

## Result

The approval covers this one connection.
To connect again, review the route again.
A route can have up to four bastions.

## If it fails

- **A fingerprint does not match.** Do not continue.
  See {topic:trouble.host-key}.
- **SSH Route Failure names a hop.** The connection stopped at that server.
  Check the network, the account and the key for it, and that the server before it permits forwarding.
- **SFTP or a probe is unavailable.** They need a direct connection.

## Related topics

- {topic:trust.host-keys}
- {topic:trust.authentication}
