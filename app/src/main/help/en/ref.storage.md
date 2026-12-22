# What Audatty stores and where

Audatty keeps its data in the `.audatty` folder of your home folder.

| File or folder | Contents |
|---|---|
| `settings.json` | Settings, groups, profiles, tags and input sequences |
| `known_hosts` | Saved server host keys |
| `sensitive-text.vault` | Sensitive values, protected by your PIN |
| `mcp-token-verifier.dat` | A check value for the permanent AI token, not the token |
| `workspace-profiles-v1.json` | Saved workspaces |
| Other `*-v1.json` files | Window positions and layouts |
| `snippets` | Your snippet templates |
| `logs` | Application logs |

## Never stored

Passwords, private key passphrases, the contents of private keys, terminal transcripts and raw probe output are not saved in settings or logs.

Files that you export or capture, and private keys that you generate, are where you chose to save them.
Ordinary input sequences and snippet variables are plain text, so put secrets only in sensitive entries.

## Back up

Close Audatty and copy the folder.
The folder names your servers and accounts, so protect the copy.
