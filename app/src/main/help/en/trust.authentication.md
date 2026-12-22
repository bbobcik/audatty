# Authentication methods

Audatty signs in with a password, a private key file or the server's own questions.

## Methods

| Method | What happens at sign-in |
|---|---|
| **Password** | A window asks for the password, with a button to show what you type |
| **Private key** | Audatty signs with the key file, and asks for its passphrase if it has one |
| **Keyboard-interactive** | A window shows each question of the server, for example for a one-time code |

Set the method on the **Authentication** page of a profile or a group.
A blank value inherits the method of the group above.

## Private key files

OpenSSH private keys and PuTTY `.ppk` files work.
The **Connect** window also accepts an OpenSSH user certificate under **User certificate (optional)**.
You get up to three attempts to enter a passphrase.

## What Audatty keeps

Audatty saves the path of the key file.
It never saves passwords, passphrases or the answers to server questions.
After a reconnect you enter them again.

## Not available

An SSH agent, agent forwarding, security keys, smart cards and Kerberos sign-in are not available in this version.

## Related topics

- {topic:trust.key-enrollment}
- {topic:trouble.authentication}
- {topic:trust.sensitive-text}
