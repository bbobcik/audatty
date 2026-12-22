# Platform values

`PlatformCatalog` holds the `platform_` values of each Linux release.
This page records how they were verified, so that a new release can be checked the same way.

## Method

Checked on 2026-12-22 in disposable `linux/amd64` containers of the images named below.
In each container the catalog's own `pkg_refresh` and `pkg_install` commands installed the packages that own the values.

| Values | Check |
|---|---|
| `pkg`, `pkg_install`, `pkg_refresh` | The commands ran |
| `service_manager`, `service_ctl` | The program exists after its package is installed |
| `ssh_unit`, `cron_unit`, `firewall_unit`, `time_unit` | A unit or init file of that name exists after its package is installed |
| `ca_dir`, `ca_update`, `ca_bundle` | A new CA certificate in `ca_dir` appears in `ca_bundle` after `ca_update` |
| `admin_group` | The distribution's sudoers file grants the group without a change |
| `auth_log`, `syslog` | The log service configuration names the file, and the log service belongs to a default installation |

A default time or firewall service was taken from the dependencies of the base packages or package groups.
A container has no running init system, so no service was started and no log line was written.

## Releases verified

| Platform | Releases | Image |
|---|---|---|
| Debian | 8, 9, 10, 11, 12, 13 | `debian` and `debian/eol` |
| Ubuntu | 14.04, 16.04, 18.04, 20.04, 22.04, 24.04, 24.10, 25.04, 25.10, 26.04, 26.10 | `ubuntu` |
| RHEL family | 7.9, 8.10, 9.9, 10.3 | `centos` and `almalinux`, which stand in for RHEL |
| Fedora | 40 to 45 | `fedora` |
| SUSE | 15.6, 16.0, Tumbleweed 20261221 | `opensuse/leap` and `opensuse/tumbleweed`, which stand in for SLES |
| Alpine | 3.17 to 3.25 | `alpine` |
| Arch | 20261220 | `archlinux` |

Releases whose mirrors have moved installed their packages from `archive.debian.org`, `old-releases.ubuntu.com` or `vault.centos.org`.

### Checked from package contents

The programs of Debian 7 and CentOS 6, which stands in for RHEL 6, stop with a segmentation fault on the kernel used for the check.
Their packages were therefore unpacked in a current container and read without running them.
This confirms the files, the sudoers and log configuration, and the package groups, but no command was run.

### Checked from vendor documentation

No image of SLES 11 and 12 was available, so their values come from SUSE's documentation on 2026-12-22.
A value that the documentation does not state was removed from the catalog.

| Release | Values kept | Source |
|---|---|---|
| SLES 12 | systemd, `sshd`, `SuSEfirewall2`, `ntp`, `zypper install`, `zypper refresh` | SLES 12 SP5 administration and security guides |
| SLES 11 | `zypper`, `SuSEfirewall2`, `ntp` | SLES 11 SP4 release notes, where `ntp` rests on the mention of `rcntp` |

## Findings

- Fedora 44 and 45 have no `/etc/pki/tls/certs/ca-bundle.crt`, so Fedora uses the extracted bundle, which also exists on 40 to 43.
- SUSE, Alpine, Arch and RHEL 6 ship sudoers with the `wheel` rule commented out, so `admin_group` is not set for them.
- RHEL 6 changes `ca-bundle.crt` only after `update-ca-trust enable`, so `ca_dir` and `ca_update` are not set for it.
- SUSE 16 and Tumbleweed have no log service in their default patterns, so their log files are not set.
- Debian 12 and 13 list `rsyslog` as optional, so their log files are not set.
- CentOS 6 has no `/etc/os-release`, which matters for detecting a platform.

## Lifecycle

A release counts as supported while its vendor maintains it without a paid extension.
The dates were checked on 2026-12-22.

| Releases | Basis |
|---|---|
| Debian 12 and 13, Ubuntu 22.04, 24.04, 26.04 and 26.10, SLES 15 and 16, Alpine 3.22 to 3.25 | The vendor pages |
| RHEL 8 to 10 | Red Hat's life cycle page states ten years of full and maintenance support, and the oldest of them, RHEL 8, was released in 2019 |
| openSUSE Leap 16.0 | The openSUSE lifetime page, as quoted by a web search, states maintenance until at least October 2027 |
| Fedora 44 and 45 | Third-party lists only, because Fedora's own pages could not be read |

Fedora 43 counts as unsupported.
The sources give end dates from 2026-11-28 to 2026-12-09, all before the check.
openSUSE Leap 15.6 ended on 2026-04-30, but SUSE 15 stays supported through SLES 15.
