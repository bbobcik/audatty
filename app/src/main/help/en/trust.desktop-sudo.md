# Desktop sudo

Desktop sudo asks for the sudo password in an Audatty window instead of in the terminal.

## When to use it

A long `sudo` password is tedious to type, and the terminal does not show who is asking for it.

Use desktop sudo when:

- you run `sudo` often and keep the password in the vault,
- you want to see the command, user and host before you answer,
- you want the password entered in a separate window.

## Before you start

You need:

- A connected session with a verified direct connection, running Bash or Zsh.
- Python 3 on the server, and a home folder that only your account can change.
- A server that allows a second session channel on the same connection.

## Steps

1. Choose {menu:session.settings} and open **Desktop Sudo**.
2. Select **Set Up Desktop Sudo…** and select **Continue**.
   The activation snippet opens for review.
3. Read the snippet and send it.
4. Run `sudo` in the terminal as usual.
   Audatty reports that an approval is pending.
5. Open **Session Settings** for that session and select **Review Sudo Request…**.
6. Check the verified server, and check the user, host and command that the server reports.
7. Enter the password, or choose a saved sensitive value, and select **Send**.

## Result

`sudo` continues.
Only the server's address and account under **Verified SSH** are checked by Audatty, and the rest comes from the server.

A request expires after 60 seconds.
**Stop Desktop Sudo** ends the helper, and `unalias sudo` removes the shell alias.
`command sudo` asks in the terminal as before.

## If it fails

- **Desktop sudo cannot start.** Check Python 3, the permissions of your home folder and the session limit of the server, or use `sudo` in the terminal.
- **Delivery could not be confirmed.** Look at the terminal before you run `sudo` again.
- **The request expired.** Run `sudo` again.

## Related topics

- {topic:trust.sensitive-text}
- {topic:input.snippets}
