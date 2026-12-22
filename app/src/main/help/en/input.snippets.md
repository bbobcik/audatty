# Target server snippets

Snippets are ready-made shell commands that Audatty prepares for the server that you are connected to.

![](img/screens/snippets.png)

## Open it

Show a connected session and choose {menu:shell.snippets}.

## Controls

| Control | What it does |
|---|---|
| **Snippet category** | Bash, Zsh, fish or Generic |
| **Snippet** | The snippet and its description |
| **Review Snippet** | Opens the final text in the Command Editor, where you send it |
| **Install…** | Starts the installation wizard, see {topic:input.install} |
| **Copy Built-in to Local** | Copies the built-in templates to your `.audatty` folder for editing |
| **Refresh** | Reads your local templates again |

The built-in snippets enable shell integration, set a color prompt, install a public key and set up desktop sudo approval.
Bash also has the shell timeout setup and the tmux companion.
Generic has presets for Readline and tmux.

## Defaults and limits

- The preview shows the template, and **Review Snippet** shows the text with your values filled in.
- A snippet changes nothing until you send it.
- Some snippets write files in the account's home folder, so read them before you send them.
- A local template in `.audatty/snippets` is used instead of the built-in one of the same name.

## Related topics

- {topic:input.install}
- {topic:input.variables}
- {topic:term.history}
