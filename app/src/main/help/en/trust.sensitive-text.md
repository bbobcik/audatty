# Sensitive text and the vault

Send a password or another secret to the terminal without typing it in plain view, and keep it in a PIN-protected vault if you need it again.

## When to use it

Programs on a server ask for secrets, and long secrets are hard to type.
A note file or the clipboard would expose them.

Use it for:

- a long generated password of a database or an administrator account,
- a passphrase that you need on several servers,
- a token that you send once and do not keep.

## Before you start

Open a session and make sure that the program in the terminal is asking for the secret.

## Steps

1. Choose {menu:session.inputSequences}.
2. To send a value once, select **Send One-Off Sensitive Text…**, enter it and send it.
3. To save a value, create a **Sensitive** entry in an Input Sequences catalog.
4. When you save the first value, choose a PIN of 2 to 32 digits.
5. To send a saved value, select the entry and select **Send**.
   If the vault is locked, enter the PIN.

## Result

The value goes to the session that the window names.
Settings hold only a reference to the vault entry.

**Lock Vault** locks the vault at once.
Audatty also locks it when Windows locks the workstation, when the computer sleeps and when Audatty closes.
On Windows, the vault file is tied to your Windows account.

The program on the server can still show or record what you send.

## If it fails

- **The text was not sent.** The session or the selected entry changed.
  Check both and try again.
- **The vault file cannot be accessed.** Check the `.audatty` folder in your home folder.

## Related topics

- {topic:input.sequences}
- {topic:trust.desktop-sudo}
- {topic:trust.credential-migration}
