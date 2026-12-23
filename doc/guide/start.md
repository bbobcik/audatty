[Audatty](../../README.md) / [Guides](README.md)

# Connect to your first server

You’ll need the server’s address, your username and a way to sign in.
Ask the administrator for the SSH port (usually 22) and the server’s **host key fingerprint**.
That fingerprint lets you check that you reached the right machine.
For a home server, you can get it from a trusted console on the machine itself.

## Start Audatty

If you already have the Windows application, open **Audatty.exe** and skip to [Connect](#connect).

To run from source, install a **Java Development Kit (JDK) 25** and Git.
Check that `java -version` reports version 25.
From a terminal on your desktop, get the source once:

```sh
git clone https://github.com/bbobcik/audatty.git
cd audatty
```

Run the command for your system from the folder containing `gradlew`.

| System | Command |
| --- | --- |
| Windows PowerShell | `.\gradlew.bat :app:run` |
| Linux with Bash | `bash ./gradlew :app:run` |

The included Gradle wrapper downloads the build tools and dependencies on the first run.
Leave that terminal open while you use Audatty.
If Gradle uses an older Java version, check that `JAVA_HOME` points to your JDK 25 installation.

## Use your OpenSSH config

If you already use named hosts in `~/.ssh/config`, look under **OpenSSH config** in the connection tree.
Select a host and check **Effective settings** for the destination, account and any directives Audatty can’t apply.
Audatty reads the file at startup and keeps its own preferences separately.

Double-click the host to connect and follow the fingerprint check below.
For a host you haven’t configured yet, start with **New Connection…**.

## Connect

1. Choose **Connections → New Connection…**.
2. Fill in **Host**, **Port** and **Username**.
3. Choose **Password**, **Private key** or **Keyboard-interactive** to match your account.
   For a key, select the private key file and use **Validate key**.
4. Select **Connect**.
   If **Trust SSH host key** appears, compare the whole fingerprint with the one you obtained independently.
   Choose **Trust and Save** only if they match.
   If you’re unsure, cancel and verify the address and fingerprint.
5. Answer any sign-in prompts.
   When the remote shell opens, try `hostname` on a Linux server to see its name.

![The Connect window with server, account and authentication fields](../../app/src/main/help/en/img/screens/connect-dialog.png)

## Save the connection

Saving the host key tells Audatty which server to trust.
To remember the address and account too, right-click the connection in the tree and choose **Save as Profile…**.
Give it a name you’ll recognize, such as **Home lab**.
Next time, double-click that profile to connect.

## If you can’t connect

- **Connection timed out** — Check the address and port, then check whether you need a VPN.
- **Authentication failed** — Confirm the username and whether the server accepts your chosen sign-in method.
- **SSH host key changed** — Stop and confirm the new fingerprint through a trusted channel.
  A server rebuild and an impersonation attempt can produce the same warning.

Next, [save a frequently used command](home.md#save-a-command-in-your-own-words), [download a file](files.md) or [organize several sessions](sessions.md).
