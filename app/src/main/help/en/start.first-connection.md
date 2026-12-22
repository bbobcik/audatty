# Make your first connection

Open an SSH session to a server that you have not saved yet.
You can keep the connection as a profile afterwards.

## When to use it

You have an address and an account, and you want a shell without setting anything up first.

Typical cases are:

- a server that you were just given,
- a single visit to fix one thing,
- a test that your access works before you save a profile.

![](img/screens/connect-dialog.png)

## Before you start

You need:

- The host name or IP address of the server, and its SSH port if it is not `22`.
- Your user name on that server.
- Your password, your private key file, or the answers to the server's login questions.
- The fingerprint of the server's host key, from your administrator or another source that you trust.

## Steps

1. Choose {menu:connection.new}, or press {key:connection.new}.
   The **Connect** window opens.
2. Enter **Host**, **Port** and **Username**.
3. Under **Authentication**, choose how you sign in.
   - **Password** asks for the password after you select **Connect**.
   - **Private key** shows a field for the key file.
     Select **Validate key** to check the file before you connect.
   - **Keyboard-interactive** shows the questions that the server sends, for example for a one-time code.
4. Select **Connect**.
5. If **Trust SSH host key** appears, compare the fingerprint with the one from your trusted source.
   Select **Trust and Save** only if they are the same.
   Otherwise select **Cancel** and ask your administrator.

## Result

The terminal opens and shows the server's prompt.
Audatty keeps the host key and checks it at each later connection.

The connection is temporary until you save it.
To keep it, right-click its row in the connection tree and choose **Save as Profile…**.

## If it fails

- **The host name could not be resolved.** Check the spelling, your DNS and your VPN.
- **The connection could not be opened, or it timed out.** Check the port, and check that your network can reach the server.
- **Authentication failed.** Check the user name and the method that you chose.
- **The host key was rejected or changed.** See {topic:trouble.host-key}.

## Related topics

- {topic:trouble.host-key}
- {topic:net.forwarding}
- {topic:start.shortcuts}
