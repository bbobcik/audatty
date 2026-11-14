# OpenSSH compatibility

Audatty reads OpenSSH configuration at startup as an external source.
Select the **OpenSSH config** group in the connection tree to choose **Show all aliases** or **Show first alias per Host entry**.
The compact view keeps the first literal alias on each `Host` line and keeps open sessions visible.
**Find Saved Connections** can still find and reveal any imported alias.
Separate `Host` entries keep their own rows, even when they point to the same server.
The Effective Settings view shows the profile Audatty will use alongside the results of a read-only OpenSSH review.
Review values that differ are marked in the view.
Existing source-qualified IDs, overlays, destinations, and host-key checks stay on the established launch path.
Audatty uses the credential selected in the profile even when matching OpenSSH rules list additional keys, certificates, or an agent.
A matching rule that redirects the reviewed endpoint or requires a proxy stops the attempt with a reason in the dialog and application log.
Aliases found only in included files are available to the review resolver for existing aliases and do not become new launch profiles.
For legacy quoted or wildcard-only profile labels, the review requires a literal alias.

| Directive or context | Read-only review | Audatty launch |
| --- | --- | --- |
| Global directives and `Host` | First applicable scalar value. Supports positive and negated patterns, `*`, and `?` for a literal alias. | Existing literal-host import behavior. |
| `HostName`, `User`, `Port` | Host name, login account, and numeric port with the contributing source line. Supports `%h` in `HostName`. | Uses the already imported profile values and the normal host-key policy. |
| `Include` | Reads files in argument order, sorts matching files within each filename glob, and restores the parent scope after each file. | Startup review only. |
| `Match` | First-pass `all`, `host`, `originalhost`, `user`, and `localuser`. Supports conjunctions and negated patterns. | Startup review only. |
| `IdentityFile` | Shows the locations of ordered, explicitly configured identities. Hides paths. | Existing import selects one file. The authentication adapter does not try other identities. |
| `CertificateFile`, `IdentityAgent`, `IdentitiesOnly`, `ForwardAgent` | Reports imported authentication directives that require separate support. | This review never authorizes certificate or agent use, selects another identity, or enables forwarding. |
| `ProxyJump`, `HostKeyAlias`, known-hosts file directives, and hostname canonicalization | Reports route or trust settings without applying their arguments. | No route or trust changes are authorized by the review. |
| `Match exec`, `ProxyCommand`, `LocalCommand`, `KnownHostsCommand` | Displays the execution class with its source line and omits the command argument. | The review invokes no command. |
| Canonical/final passes and environment-dependent conditions | Reports conditions outside the first-pass subset. | Explicit route and runtime qualification are separate. |

Provenance uses the original root line or an include number and line.
Relative Include paths are anchored to the user configuration directory.
When opening an explicitly supplied fixture source, its parent serves as that directory.
Absolute paths, `~/`, and filename globs are supported.
The reader reports unsupported expansions, recursive includes, inaccessible files, and bounded scan limits without showing their paths.
Directory globs, environment expansion, identity token expansion, system-wide defaults, and default identity file discovery are outside this review.
The numeric port is validated independently of the installed SSH executable.

OpenSSH itself may execute a command for `Match exec`, including when printing configuration with `ssh -G`.
Use a disposable, reviewed config when comparing results with the executable.

[OpenSSH client configuration manual](https://man.openbsd.org/ssh_config.5)
