# Built-in snippets

Audatty comes with ten snippets for the shell of the server that you are connected to.

## The snippets

| Snippet | Bash | Zsh | fish | Generic |
|---|---|---|---|---|
| **Enable AudaTTY Shell Integration** | Yes | Yes | Yes | No |
| **Apply Color Prompt Preset** | Yes | Yes | Yes | No |
| **Install SSH Public Key** | Yes | Yes | Yes | No |
| **Enable sudo Askpass** | Yes | Yes | Yes | No |
| **Set Up Shell Timeout** | Yes | No | No | No |
| **Install tmux Timeout Companion** | Yes | No | No | No |
| **Readline editing and completion** | No | No | No | Yes |
| **tmux session defaults** | No | No | No | Yes |
| **Service status** | No | No | No | Yes |
| **Restart service** | No | No | No | Yes |

## Send or install

**Review Snippet** opens the text in the Command Editor, and sending it affects the server once.
**Install…** makes the change permanent, after it shows each effect, see {topic:input.install}.
**Service status** and **Restart service** can only be sent, because they act on the server once.

The wizard puts shell settings between the lines `# >>> Audatty name >>>` and `# <<< Audatty name <<<` of a startup file.
To remove a snippet, delete that block and start a new shell.

| Shell | Startup file |
|---|---|
| Bash | `~/.bashrc` |
| Zsh | `.zshrc` in `ZDOTDIR` or in the home folder |
| fish | `fish/config.fish` in `XDG_CONFIG_HOME` or in `~/.config` |

The wizard refuses Bash when a login file exists that does not load `.bashrc`.
It refuses Zsh when `.zshenv` sets `ZDOTDIR` and the current shell does not have it.

## Enable AudaTTY Shell Integration

The shell reports where each command starts and ends, its exit status and the current folder.
This gives you {topic:term.history}.

- **Needs:** Bash 5.1 or later with `promptvars`, Zsh or fish, at an interactive prompt.
- **Sent:** changes the current shell and keeps your prompt and prompt hooks.
- **Installed:** adds a block to the startup file.
- **Note:** the folder is not reported when the server's host name has unusual characters.

## Apply Color Prompt Preset

The prompt shows the user, the host and the current folder in color.
In Zsh and fish it also shows the exit status of a failed command.

- **Sent:** replaces the prompt of the current shell.
- **Installed:** adds a block to the startup file.
- **Undo:** remove the block and start a new shell.

## Install SSH Public Key

Adds one OpenSSH public key to `~/.ssh/authorized_keys` of the account.
You choose the key with **Choose .pub File…**.

- **Sent:** creates `.ssh` and the file if needed, makes them private and adds the key once.
- **Installed:** adds the key, and refuses a `.ssh` folder that others can access.
- **Refused:** a `.ssh` folder or a key file that is a symbolic link.
- **Undo:** delete the key's line from the file.

See also {topic:trust.key-enrollment}.

## Enable sudo Askpass

A new `sudo` command in this shell asks for the password in an Audatty window.
You type it there or choose a saved sensitive value.

- **Needs:** `python3` on the server, without it `sudo` asks in the terminal.
- **Sent:** defines the alias in the current shell, and refuses when `sudo` already has an alias or a function.
- **Installed:** adds a block to the startup file.
- **While it runs:** a private `.audatty-askpass.*` folder exists in the home folder and is then removed.
- **Undo:** `unalias sudo; unset -f _audatty_sudo`, or in fish `functions -e sudo`.

{topic:trust.desktop-sudo} is a different feature, which uses its own connection channel.

## Set Up Shell Timeout

Lets Audatty see the idle timeout of the shell and hold it, see {topic:session.keepalive}.

- **Needs:** Bash 5.1 or later with `promptvars`, with Emacs editing mode for holds.
- **Sent:** adds hooks to the current shell, so send it after your usual prompt setup.
- **Installed:** adds a block to the startup file.
- **Undo:** remove the block and start a new shell.

## Install tmux Timeout Companion

A small program that makes shell holds work inside tmux.

- **Needs:** `python3` on the server.
- **Sent or installed:** writes `~/.local/bin/audatty-tmux-timeout`, which only your account can run.
- **Use:** with the shell timeout snippet loaded, `audatty_tmux name` attaches to the tmux session `name`.
- **State:** the program keeps files in `~/.audatty-tmux-timeout`.
- **Undo:** delete the program and that folder.

## Readline editing and completion

Sets how programs that use Readline, among them Bash, complete and edit a line.
Completion ignores case, and in Emacs mode the arrow keys search the history and move by words.

- **File:** the file named by `INPUTRC`, otherwise `~/.inputrc`.
- **Sent or installed:** adds a block, and keeps the system settings when it creates the file.
- **Takes effect:** when you open the program again.

## tmux session defaults

Turns on the mouse, numbers windows and panes from 1, keeps 20,000 lines of history and switches panes with Ctrl and the arrow keys.
It also allows passthrough and selects a 256-color terminal type where the server supports them.

- **File:** your existing tmux configuration, otherwise `~/.tmux.conf`.
- **Refused:** two different tmux configuration files in the account.
- **Takes effect:** in a new tmux server, or after `tmux source-file`.

## Service status

Shows the state of one service, with the service manager of the server.

- **Needs:** a platform on a tag of the connection, see {topic:conn.tags}, and a variable `service_name`, see {topic:input.variables}.
  Without them Audatty names the missing variable and prepares nothing.
- **Sent:** runs `systemctl`, `rc-service` or `service`, through `sudo` when the account is not root and `sudo` exists.
- **Check:** the platform describes the saved connection, so after `ssh` to another host or inside a container the command can be wrong.

## Restart service

Restarts one service.
It needs the same platform and `service_name`, runs through the same commands and calls for the same check as **Service status**.

## Change a built-in snippet

Select **Copy Built-in to Local** and edit the copy in the `.audatty/snippets` folder.
The copy is used instead of the built-in snippet of the same name, and **Refresh** reads it again.

## Related topics

- {topic:input.snippets}
- {topic:input.install}
- {topic:ref.snippet-variables}
