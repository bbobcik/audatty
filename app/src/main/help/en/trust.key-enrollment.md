# Enroll an SSH key

Enrollment prepares a key for a profile and checks that the server accepts it.

## When to use it

A password can be guessed or reused, and you must type it each time.
A key avoids this, but if you switch before you test it, you can lock yourself out.
Enrollment lets you check the key first.

Use it to:

- move a server from password sign-in to a key,
- prepare the public key that an administrator asks for,
- replace an old key and confirm that the new one works.

## Before you start

You need:

- A saved profile whose server already has a saved host key.
- A way to get your public key onto the server, for example your administrator or an existing session.

## Steps

1. Select the profile and select **SSH Key Enrollment…**.
2. Check the host, port and account that the window shows.
3. Select **Choose Private Key…** to use an existing file, or **Generate Key…** to create a new Ed25519 key.
   The public key line appears.
4. Copy the public key line.
5. Give it to your administrator, or add it to the `authorized_keys` file of the account on the server.
6. Select **Verify Login**.
   Audatty reports that it verified the key.

## Result

The key signs in to this account.

A generated key has no passphrase.
Protect the file, because anyone who can read it can sign in as you.
Keep your previous way of signing in until **Verify Login** succeeds.

## If it fails

- **The key cannot be created.** Choose a new file name in a private folder that you can write to.
- **The key file cannot be read.** Choose a file that contains one supported key.
- **The login cannot be verified.** Check the saved host key, and check that the public key is installed for this account.

## Related topics

- {topic:trust.authentication}
- {topic:input.snippets}
- {topic:trust.safety-net}
