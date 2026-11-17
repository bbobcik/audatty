# Bundled Server Snippets

## Overview

These resources form the interactive shell snippets rendered by `ServerSnippets.render`.

## Interface

- [Shell integration](../../../app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/integration.bash) and [directory reporting](../../../app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/integration-cwd.sh) supply shell observations to Audatty.
- [Prompt preset](../../../app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/prompt.bash) and [shell timeout](../../../app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/timeout.bash) supply Bash customization.
- [Public key snippet](../../../app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/public-key.sh) and [sudo wrapper](../../../app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/sudo.sh) provide reviewed SSH account setup and sudo askpass integration.
- [tmux timeout installer](../../../app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/tmux-timeout.sh) carries the [per-account companion](../../../app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets/tmux-timeout.py).

## Invariants

- `ServerSnippets.render` requires a public key for the public-key task and limits the timeout tasks to Bash.
- The Bash integration checks that the shell is interactive and supports the installed hooks before activating them.
- The public-key snippet rejects symlinked SSH authorization paths.

## Side Effects

- When a user sends and executes a rendered snippet, it can change the remote shell's hooks, prompt, or functions.
- The public-key and tmux companion snippets can also write files under the remote account's home directory.

## Verification

From the repository root, run `bash ./gradlew :app:test` on Linux or `./gradlew.bat :app:test` on Windows.
