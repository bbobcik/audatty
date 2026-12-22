# Platform Tags Design

Status is implemented on 2026-12-22.
Log entries carry the reason and recovery text, but not the platform ID that [Diagnostics](#diagnostics) allows.
The support dates of Fedora 44 and 45 and openSUSE Leap 16.0 were not read from the vendor pages themselves, see [platforms.md](../../../doc/components/settings/platforms.md#lifecycle).
The [implementation plan](../plans/2026-12-22-platform-tags.md) lists the tasks.

## Goal

A tag can state which Linux distribution its servers run.
Audatty then supplies the names and paths that differ between distributions, so that one snippet or input sequence fits all of them.

```text
sudo journalctl -u @@{platform_ssh_unit}@@ --since -1h
```

The unit becomes `ssh` on Debian and `sshd` on the RHEL family, and the operator reviews the exact command before it goes out.

## Decisions

| Topic | Decision |
|---|---|
| Carrier | An optional platform on an ordinary tag, not a set of predefined tags |
| Version | Stored on the tag, so Rocky 8 and Rocky 9 need separate tags |
| Priority | Connection, group, tag, `.env`, platform, application |
| Names | Prefix `platform_`, not reserved |
| Platforms | Debian, Ubuntu, RHEL family, Fedora, SUSE, Alpine and Arch |
| Detection | Only when the user asks, and no tag changes without approval |
| Unquoted values | A new qualifier `@@{name@R}@@` inserts your own and platform values as they are |

## Findings that shape the design

- Tags already carry snippet variables, reach profiles through groups and apply to imported hosts.
- A tag label must be unique without regard to case.
  Adding a predefined "Debian" tag could therefore make settings that already have one invalid.
- `SnippetExpressions` quotes every result as one shell word.
  A variable can hold a unit name, path or program name, but not a command with arguments.
  The existing `@Q` does the opposite of unquoting, because it keeps the quotes as part of the text.
- Input sequences know only `${text:…}`, `${word:…}` and `${integer:…}`, and cannot read snippet variables.
  `${var:name}` is a valid Bash substring expansion, so it cannot become the new form.
- `ScopedSnippetVariables.Effective` uses a null scope to mean `.env`, which leaves no way to name a platform as the source.
- `StandardProbeCatalog` keeps one validated field from at most 2 KiB of output.
  It already reduces several lines to one value for the SSH service probe.
- Every probe in that catalog is offered in Connection Probes, in Canary Probes and over MCP.

## Platform on a tag

`TagDefinition` gains an optional platform with two parts.

- **Platform** is a catalog ID such as `rhel`.
- **Version** is optional and names a release, for example `9`, `24.04` or `3.20`.

The New Tag and Rename or Recolor dialogs offer both fields.
Choosing a platform for a new tag suggests a label, which the user can change.
Arch has no version, so its version field is disabled.

Every edit of a tag must keep its platform.
`ConnectionOrganizationDesktop.saveTagNotifications` and `ConnectionTagDialog.edit` rebuild the record field by field and would otherwise drop it.

### Loading

- Settings without a platform load as before.
- An unknown platform ID or malformed version never prevents the settings from loading.
  Audatty keeps the stored value, shows it as **Unrecognized platform** and supplies no values for it.
- The editor accepts only platforms from the catalog and versions in the form of that platform.
- An older Audatty version ignores the platform and drops it when it next saves the settings.

## Which platform applies

A profile has at most one platform, and values of two platforms are never mixed.

1. Rank the matching tags by where they are assigned, then by their depth in the tag hierarchy.
   A tag on the connection and its parent tags come before every group tag, and a closer group comes before a farther one.
   This differs from other tag settings, where a parent tag can rank the same as a tag of a group.
2. Take the best rank that has a tag with a platform.
3. If that rank has several, prefer Ubuntu over Debian, and a tag with a version over one of the same platform without it.
4. If different platforms or versions still remain, the platform is **ambiguous** and supplies no values.

The stable tag ID, which breaks ties for other settings, must not decide here, because it is random.
The ranking must therefore expose ranks and not only the final order.
An unrecognized platform at the best rank also supplies no values, and Audatty does not continue to a farther tag.
A temporary connection without a saved profile has no platform.

## Variables

### Priority

The first source that has the variable wins.

1. Saved connection
2. Closest group
3. Best matching tag
4. `.env` file next to the snippet
5. Platform
6. Application setting

An empty value still wins at its place.
An application value named `platform_…` applies only where the platform supplies nothing.
Existing variables with these names keep working, except that an application value now yields to a platform.

Each effective value records its source explicitly instead of using a null scope for `.env`.
The connection editor shows a source such as `Platform · Ubuntu 24.04`.
It also shows the platform of the profile and the tag that supplied it, or the reason why there is none.
The Snippet Variables tab of a tag lists the values from its own platform as read-only rows.

### Names

| Variable | Meaning |
|---|---|
| `platform_id` | `debian`, `ubuntu`, `rhel`, `fedora`, `suse`, `alpine` or `arch` |
| `platform_family` | `debian`, `rhel`, `suse`, `alpine` or `arch`, where Ubuntu belongs to `debian` and Fedora to `rhel` |
| `platform_version` | The version from the tag |
| `platform_service_manager` | `systemd`, `openrc`, `upstart` or `sysvinit` |
| `platform_service_ctl` | The program that controls services |
| `platform_ssh_unit` | The SSH server service |
| `platform_cron_unit` | The cron service |
| `platform_firewall_unit` | The default firewall service |
| `platform_time_unit` | The default time synchronization service |
| `platform_pkg` | The package manager |
| `platform_pkg_install` | The command that installs packages, for use with `@R` |
| `platform_pkg_refresh` | The command that refreshes the package lists, for use with `@R` |
| `platform_admin_group` | The group whose members may use `sudo` |
| `platform_auth_log` | The sign-in log file |
| `platform_syslog` | The general system log file |
| `platform_ca_dir` | The folder for additional CA certificates |
| `platform_ca_bundle` | The combined CA certificate file |
| `platform_ca_update` | The program that rebuilds the CA certificate file |

`platform_` values describe the distribution's defaults.
A server with a different setup is corrected with a variable on its connection, group or tag.

### Missing and unknown versions

No value is better than a wrong value.

- With a version that the catalog knows, Audatty supplies the values of that release.
- Without a version, it supplies a value only if every supported release of the platform in the catalog has the same one.
- A version that the catalog does not know, such as a newer release, is treated as missing, and the editor says so.

A release counts as supported while it receives standard or community long-term maintenance, without a paid extension.
The catalog records this with each Audatty release, so results do not depend on the current date.
A tag for a legacy release needs its version.
For example, `RHEL family` without a version supplies `systemd`, which is wrong for RHEL 6.

## Catalog

The catalog is fixed data in the `settings` module, next to the tag ranking and variable resolution that use it.
Each platform states all its values, and nothing is inherited between platforms when a value is looked up.

The values below were the design input, and [platforms.md](../../../doc/components/settings/platforms.md) records how they were verified.
A dash means that the variable stays unset.

### Services and tools

| `platform_…` | Debian | Ubuntu | RHEL family | Fedora | SUSE | Alpine | Arch |
|---|---|---|---|---|---|---|---|
| `service_manager` | `systemd` | `systemd` | `systemd` | `systemd` | `systemd` | `openrc` | `systemd` |
| `service_ctl` | `systemctl` | `systemctl` | `systemctl` | `systemctl` | `systemctl` | `rc-service` | `systemctl` |
| `ssh_unit` | `ssh` | `ssh` | `sshd` | `sshd` | `sshd` | `sshd` | `sshd` |
| `cron_unit` | `cron` | `cron` | `crond` | `crond` | `cron` | `crond` | `cronie` |
| `firewall_unit` | – | `ufw` | `firewalld` | `firewalld` | `firewalld` | – | – |
| `time_unit` | by release | by release | `chronyd` | `chronyd` | `chronyd` | – | `systemd-timesyncd` |
| `pkg` | `apt-get` | `apt-get` | `dnf` | `dnf` | `zypper` | `apk` | `pacman` |
| `pkg_install` | `apt-get install` | `apt-get install` | `dnf install` | `dnf install` | `zypper install` | `apk add` | `pacman -S` |
| `pkg_refresh` | `apt-get update` | `apt-get update` | `dnf makecache` | `dnf makecache` | `zypper refresh` | `apk update` | – |
| `admin_group` | `sudo` | `sudo` | `wheel` | `wheel` | – | – | – |

The two package commands contain neither `sudo` nor an option such as `-y`.
The package manager therefore keeps its normal confirmation.
`apk add` does not ask by default, and `apt-get install` asks only when it would change more than the named packages.
Arch has no `pkg_refresh`, because refreshing the lists without a full upgrade can lead to a partial upgrade, which Arch does not support.

### Files

| `platform_…` | Debian, Ubuntu, Alpine | RHEL family, Fedora | SUSE | Arch |
|---|---|---|---|---|
| `ca_dir` | `/usr/local/share/ca-certificates` | `/etc/pki/ca-trust/source/anchors` | `/etc/pki/trust/anchors` | `/etc/ca-certificates/trust-source/anchors` |
| `ca_bundle` | `/etc/ssl/certs/ca-certificates.crt` | `/etc/pki/tls/certs/ca-bundle.crt` | `/etc/ssl/ca-bundle.pem` | `/etc/ssl/certs/ca-certificates.crt` |
| `ca_update` | `update-ca-certificates` | `update-ca-trust` | `update-ca-certificates` | `update-ca-trust` |

| `platform_…` | Debian | Ubuntu | RHEL family | Fedora | SUSE | Alpine | Arch |
|---|---|---|---|---|---|---|---|
| `auth_log` | by release | `/var/log/auth.log` | `/var/log/secure` | – | by release | `/var/log/messages` | – |
| `syslog` | by release | `/var/log/syslog` | `/var/log/messages` | – | by release | `/var/log/messages` | – |

### Values that depend on the release

| Release | Difference |
|---|---|
| Debian 11 and earlier | `auth_log` is `/var/log/auth.log` and `syslog` is `/var/log/syslog` |
| Debian 12 and later | `auth_log` and `syslog` are unset, because rsyslog is no longer installed by default |
| Debian 8 and later | `time_unit` is `systemd-timesyncd` |
| Debian 7 | `service_manager` is `sysvinit`, `service_ctl` is `service` and `time_unit` is unset |
| Ubuntu 25.10 and later | `time_unit` is `chrony` |
| Ubuntu 16.04 to 25.04 | `time_unit` is `systemd-timesyncd` |
| Ubuntu 14.04 | `service_manager` is `upstart`, `service_ctl` is `service` and `time_unit` is unset |
| RHEL 7 | `pkg` is `yum`, `pkg_install` is `yum install` and `pkg_refresh` is `yum makecache` |
| RHEL 6 | `service_manager` is `upstart`, `service_ctl` is `service`, the three `pkg` values are those of RHEL 7, `firewall_unit` is `iptables` and `time_unit` is `ntpd`, and `admin_group`, `ca_dir` and `ca_update` are unset |
| SUSE 15 | `auth_log` and `syslog` are `/var/log/messages` |
| SUSE 16 | `auth_log`, `syslog` and `admin_group` are unset |
| Fedora | `ca_bundle` is `/etc/pki/ca-trust/extracted/pem/tls-ca-bundle.pem`, because Fedora 44 removed the older path |
| SUSE 12 | `firewall_unit` is `SuSEfirewall2`, `time_unit` is `ntp`, and `cron_unit`, the log files and the three CA values are unset |
| SUSE 11 | Only `pkg`, `firewall_unit` as `SuSEfirewall2` and `time_unit` as `ntp` are set |

SUSE covers SLES and openSUSE Leap.
openSUSE Tumbleweed uses the version `tumbleweed`, and its log files are unset.

## Use in snippets

Platform variables work with the existing expressions.
The snippet picker shows the platform that applies to the session, next to the source of the template.

`platform_service_ctl` alone does not make a command portable, because the argument order differs between service managers.
A snippet branches on the service manager instead.

```sh
case @@{platform_service_manager:?}@@ in
  systemd) systemctl restart @@{platform_ssh_unit:?}@@ ;;
  openrc)  rc-service @@{platform_ssh_unit:?}@@ restart ;;
  *)       service @@{platform_ssh_unit:?}@@ restart ;;
esac
```

Audatty adds two built-in Generic snippets, **Service status** and **Restart service**.

- Both use this branching and take the service from your variable `service_name`, which you set for example on a tag for database servers.
- Without `service_name` or a platform, preparation stops and names the missing variable.
- They run the command through `sudo` when the account is not root and `sudo` exists.
- They are for review and sending only, and the installation wizard does not offer them.

## Unquoted values

`@@{name@R}@@` inserts the value raw, without the quotes that Audatty otherwise adds.
The shell then splits it into words and interprets it, as if the text had been typed there.

On Debian, `platform_pkg_install` is `apt-get install`:

| Expression | Text in the command |
|---|---|
| `@@{platform_pkg_install}@@ nginx` | `'apt-get install' nginx`, which fails |
| `@@{platform_pkg_install@R}@@ nginx` | `apt-get install nginx` |

One sequence can then install a package on every platform:

```text
sudo @@{platform_pkg_install@R:?}@@ ${word:package}
```

The package itself can still have a different name on each distribution, such as `apache2` and `httpd`.

Use `@R` for a command with arguments, a list of options, or a path with `~` or `*`.
Keep the quoted form for everything else.
The letter R stands for raw, and Bash gives `@R` no meaning of its own.

### Unset and empty values

A raw value that disappears can change which command runs.
If `platform_pkg_install` were silently empty, `sudo @@{platform_pkg_install@R}@@ nginx` would run `sudo nginx`.
Therefore an unset variable stops `@R` by default, and `@R` accepts the existing operators after it.

| Expression | Variable is not set | Variable is empty |
|---|---|---|
| `@@{name@R}@@` | Stops with a message | Inserts nothing |
| `@@{name@R:?}@@` | Stops with a message | Stops with a message |
| `@@{name@R?}@@` | Stops with a message | Inserts nothing |
| `@@{name@R:-text}@@` | Inserts `text` raw | Inserts `text` raw |
| `@@{name@R-text}@@` | Inserts `text` raw | Inserts nothing |

- Use `:?` where the value is the command itself, because it also stops on an empty value.
- Write `@@{name@R-}@@` for optional arguments that may be missing.
- `@R` does not combine with `@U`, `@u`, `@L` or `@Q`.
- The expressions without `@R` keep their present meaning.
  `@R` is rejected as an unsupported operator today, so no working template changes.

### Safety

A raw value is code: `;`, `$(…)`, a redirect or an unmatched quote in it takes effect in the command.

- `@R` is not allowed for `audatty_` variables, and such a template is rejected.
  Connection names, hosts and accounts can come from an imported source, so they must stay data.
- Values are still limited to one line without control characters, so a raw value cannot add a line.
- A raw value is inserted once, and expressions inside it are not expanded.
- The Command Editor, **Review Procedure** and the installation wizard show the complete text with the raw value in place.
  Paste inspection and the paste policy check that text as before.
- The value must suit the shell that runs it, because Audatty does not translate between fish and POSIX shells.
- In the shipped platform catalog, only `platform_pkg_install` and `platform_pkg_refresh` need `@R`.
  They contain only letters, digits, hyphens and single spaces, and a test enforces that.

`SnippetExpressions.render` quotes every expanded result today.
The expansion must therefore also report whether its result is raw, and only `@R` may skip the quoting.

## Use in input sequences

A normal input sequence can contain the same `@@{name}@@` expressions as a snippet.
Sensitive sequences are never expanded.

- Variables resolve for the profile of the target session, without the `.env` layer, because a sequence has no folder.
- The built-in `audatty_` variables work too, except `audatty_shell`, because a sequence is not written for a known shell.
- Values are quoted like `${text:…}`, in the POSIX form.
- All operators from snippets work, including `:-` for a default and `@R` for an unquoted value.
- An unset variable without a default stops the send and names the variable and where to set it.
  This is stricter than in a snippet, where an unset variable gives an empty value, because sequences are often sent at once.
- Variables and `${…}` parameters are replaced in one pass, so a typed or saved value is never expanded again.
- **Review Procedure** shows the final text and the platform that applies, before anything is sent.

A sequence that already contains `@@{` as plain text needs a backslash before it.

The platform describes the saved profile.
After `ssh` to another host, or inside a container, it can be wrong, which is why the review names it.

## Detect Platform

**Connections → Tags → Detect Platform…** is available for one selected profile or its session.

1. Audatty opens its own connection, as Connection Probes does, with the same host key and sign-in rules.
2. A new read-only probe runs `cat /etc/os-release`.
3. The parser keeps only `ID` and `VERSION_ID`, checks them against a strict pattern, and reduces them to one value such as `rocky 9.4`.
   The rest of the output is discarded, as for every probe.
4. Audatty maps the value to a platform and the version form that its tags use, here `RHEL family 9`.
5. The dialog compares it with the current platform and offers a change.

| Detected ID | Platform | Version on the tag |
|---|---|---|
| `debian` | Debian | Major, such as `12` |
| `ubuntu` | Ubuntu | Year and month, such as `24.04` |
| `rhel`, `centos`, `rocky`, `almalinux`, `ol` | RHEL family | Major, such as `9` |
| `fedora` | Fedora | Major |
| `sles`, `opensuse-leap` | SUSE | Major, such as `15` |
| `opensuse-tumbleweed` | SUSE | `tumbleweed` |
| `alpine` | Alpine | Major and minor, such as `3.20` |
| `arch` | Arch | None |

Other distributions are reported as not supported.
`ID_LIKE` is not used to guess, because derived distributions number their versions differently.

The dialog has one of these results.

| Result | Offer |
|---|---|
| The same platform and version | None, only a confirmation |
| No platform yet | Assign a matching tag, or create one |
| A different platform or version | Replace a directly assigned platform tag, or assign a closer one when it comes from a group |
| A tag with the suggested label exists without a platform | Set the platform on that tag, after showing how many profiles and groups it affects |
| Not supported, or no usable answer | Choose the platform by hand |

RHEL 6 and other old releases have no `/etc/os-release`, so they must be tagged by hand.
Nothing is saved until the user approves the shown change.
A replaced tag may also supply input sequences, variables or notifications, so the dialog names what the profile would lose with it.
If the profile or its tags changed in the meantime, Audatty asks the user to run the detection again.
The detected version is not stored anywhere except on a tag that the user approves.

The probe joins the common catalog and is therefore also available in Connection Probes, Canary Probes and over MCP under the existing probe permission.
It reveals no more than the existing kernel version probe does in kind.
Later probes that reveal process names, sign-ins or addresses need a separate opt-in before they join that catalog.

## Diagnostics

The user-facing message and the application log use the same reason and recovery text.
Logs contain the reason, the platform ID and the variable name, but no variable values, command text or probe output.

| Reason | Recovery |
|---|---|
| `PLATFORM_AMBIGUOUS` | Remove one of the named tags, or assign one platform tag directly to the profile |
| `PLATFORM_UNRECOGNIZED` | Choose a platform for the named tag, or update Audatty |
| `PLATFORM_NOT_SUPPORTED` | Choose the closest platform by hand, or set the variables yourself |
| `PLATFORM_DETECTION_FAILED` | Check that the profile can connect, or choose the platform by hand |
| `PLATFORM_TARGET_CHANGED` | Run the detection again |
| `SEQUENCE_VARIABLE_UNSET` | Set the named variable on the connection, group or tag, or give the sequence a default |
| `RAW_BUILT_IN_VARIABLE` | Remove `@R` from the named `audatty_` variable |

In a snippet, an unset raw variable uses the existing reason `REQUIRED_SNIPPET_VARIABLE`.

An ambiguous or unrecognized platform is reported where values are shown or used, not at every start.

## Delivery

Each step can ship on its own, together with its help topics and documentation.

1. **Unquoted values.**
   Add `@R` to snippet expressions.
   It comes first because the two package commands of step 2 need it.
2. **Platform and variables.**
   Add the platform to tags, the catalog, the new layer, the source display and the two snippets.
3. **Input sequences.**
   Add `@@{name}@@` expressions, including `@R`, and the platform in the review.
4. **Detection.**
   Add the probe, the menu command and the dialog.

Step 1 needs a short ADR that records why raw values exist and why `audatty_` variables are excluded.
Step 2 needs an ADR that records the platform layer, the rule for missing versions and the reason for using tags.
ADR 0023 defines the tag model that it extends.

| Document | Change |
|---|---|
| `conn.tags` | The platform fields and Detect Platform |
| `input.variables`, `ref.snippet-variables` | The new priority, the variable list, and `@R` with its warning |
| `ref.snippets` | The two service snippets |
| `input.sequences` | Variable expressions |
| `probe.connection`, `probe.canary` | The new probe |
| `doc/configuration/options.md`, `doc/components/app/server-snippets.md` | Settings fields, priority and expressions |

## Verification

### Catalog values

- Check every value on each supported release in a container or virtual machine, after installing the package that owns it.
  A container image often lacks cron, a firewall or a log service.
- Check legacy releases against vendor documentation when no usable image exists.
- Record the release, method and date for each value in `doc/components/settings`.
- Remove a value that cannot be confirmed.

### Automated tests

- Platform choice: direct and group tags, parent tags, equal ranks, Ubuntu with Debian, a missing version beside a set one, ambiguous and unrecognized platforms.
- Priority: each of the six sources above the next, empty values, imported hosts and temporary connections.
- Versions: known, missing, unknown, and values that differ between supported releases.
- Catalog: every value except the two package commands is a single word, and those two use only the allowed characters.
- Settings: round trip, old files without a platform, unknown IDs, malformed versions, and a platform kept through every tag edit.
- Raw values: every row of the operator table, several words, `~`, `*`, quotes, `$(…)` and an expression inside a value, in Bash, Zsh, fish and Generic.
  Also a rejected `audatty_` variable, a rejected combination with another qualifier, an escaped `\@@{name@R}@@`, and unchanged results without `@R`.
- Sequences: unset, empty and default values, values with quotes and backslashes, typed text that looks like an expression, `audatty_shell`, and no send after a failure.
- Probe parsing: quoted and unquoted fields, missing `VERSION_ID`, repeated fields, control characters, oversized output, and a missing file.
- Detection: every result in the table, a cancelled dialog, and a profile or tag that changed during the run.
- Diagnostics: the message and the log entry for every reason, without values or raw output.
- Dialog tests run headless or on an isolated display.

## Out of scope

- Detection without a request, or for several profiles at once.
- Storing detected facts for each profile.
- User-defined platforms and changes to the shipped catalog.
- Amazon Linux and derived distributions such as Linux Mint.
- Tags for server roles such as PostgreSQL or Docker host.
- The richer probe results and new diagnostic probes, which need their own design.
