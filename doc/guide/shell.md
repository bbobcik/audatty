[Audatty](../../README.md) / [Guides](README.md)

# Set up your remote shell

Audatty includes separate snippets for [local sudo prompts](#answer-sudo-prompts-on-your-desktop) and [command history](#find-a-failed-command-and-keep-its-output).
You can try either in one session before installing it.

## Answer sudo prompts on your desktop

In an interactive Bash, Zsh or fish session, the **Enable sudo Askpass** snippet lets you answer a remote sudo password prompt in a local window.
The helper needs Python 3 on the server.
Without it, sudo falls back to the terminal.

![Audatty’s Desktop Sudo dialog with a verified SSH destination, reported command, selected vault entry and a field for manual input](sudo.png)

*Illustrated example with a simulated terminal and an unlocked vault.*

1. At the shell prompt, choose **Session → Shell → Target Server Snippets…**.
2. Select your shell and **Enable sudo Askpass**.
   Choose **Review Snippet**, check the target and script, then select **Send + Enter**.
3. Run a sudo command you’re authorized to use, such as `sudo whoami`.
   If sudo already remembers your authentication or the command needs no password, there may be no prompt.
4. Check **Verified SSH** against the account and server you intended.
   The remote machine supplies **Reported user**, **Reported host** and **Command**.
   The helper adds `-A` to ask sudo to use the dialog.
   Cancel unexpected requests.
5. Select a [saved sensitive entry](reuse.md#keep-secrets-out-of-templates) or enter the password, then choose **Send**.
   Unlock the vault if prompted.
   The remote sudo process still receives the password.

Audatty can suggest the last entry you chose for the reported user and host.
Check it before sending, especially when several sessions are open.

To keep this behavior, follow the [installation steps](#install-shell-support-for-future-sessions) and select **Enable sudo Askpass**.
The separate **Session Settings → Desktop Sudo** feature uses a second SSH channel and has its own setup.
You don’t need to enable both.

## Find a failed command and keep its output

A shell’s history remembers what you typed.
Audatty’s **Command History** can also take you to what the command printed.
Your usual prompt can look exactly the same while carrying extra information for Audatty.
The shell sends invisible control sequences alongside the text you see in the terminal.
These mark the prompt and command boundaries, report the exit status (OSC 133) and identify the current directory (OSC 7).
Audatty uses the markers to match each command with its output, even if you run the same command several times.

You can try this in a single interactive shell.
If you want it every time you sign in, the installation wizard can update the account’s startup files for you.

### Try it in one shell

Use Zsh, fish or Bash 5.1 or later with `promptvars` enabled.
Start at an idle prompt in a test account.

1. Choose **Session → Shell → Target Server Snippets…**.
2. Select your shell and **Enable AudaTTY Shell Integration**.
3. Choose **Review Snippet** to open the prepared text in the Command Editor.
   Check the target session and the script, then use **Send + Enter** to run it.
   This integration lasts for the current shell.
4. Run `pwd`, then `false`, then `pwd` again, each on its own line.
   The middle command deliberately returns a failure status without printing an error.
5. Open **Session → Command History…** and choose **Next Failure**.
   Look for `false`.
   Select either `pwd` entry and choose **Preview Capture → Command and output** to see the command and its directory together.

The shell only marks commands run after integration starts.
Once output has scrolled out of history or been cleared, it may no longer be available.

## Install shell support for future sessions

The installer works on the remote account at the prompt.
It needs Linux tools including `base64`, `sha256sum` and `flock`.
Use an account whose startup files you’re allowed to change.

1. Return to **Target Server Snippets…** and choose **Install…**.
2. Select **Detect** and verify the shell and account.
   Select the snippets you want, such as shell integration or sudo Askpass, and check the destination.
3. Choose **Prepare selection** to read the exact contents, then **Inspect** to check the remote files without changing them.
4. Review the host, account and proposed file changes.
   Select **Apply reviewed plan** only when they match your intent.
5. Open a fresh shell and repeat the check for the snippet you installed.

The installer puts a marked block in the shell’s startup file and keeps backup copies of changed files under `~/.audatty-snippet-backups/`.
If the connection drops during installation, inspect again to see what changed.
To remove shell integration, remove its marked Audatty block and start a fresh shell.

## Customize the account

The same wizard can install a color prompt or set up Readline and tmux defaults.
Review each selection separately before applying the plan.
If you maintain your own setup, **Copy Built-in to Local** gives you editable templates in `.audatty/snippets`.
You can [supply values from the target profile](reuse.md) instead of maintaining separate copies for each host.
