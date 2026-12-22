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
| Debian | 12, 13 | `debian` |
| Ubuntu | 22.04, 24.04, 26.04, 26.10 | `ubuntu` |
| RHEL family | 8.10, 9.9, 10.3 | `almalinux`, which stands in for RHEL |
| Fedora | 43, 44, 45 | `fedora` |
| SUSE | 15.6, 16.0, Tumbleweed 20261221 | `opensuse/leap` and `opensuse/tumbleweed`, which stand in for SLES |
| Alpine | 3.22.8, 3.23.8, 3.24.4 | `alpine` |
| Arch | 20261220 | `archlinux` |

## Findings

- Fedora 44 and 45 have no `/etc/pki/tls/certs/ca-bundle.crt`, so Fedora uses the extracted bundle, which also exists on 43.
- SUSE, Alpine and Arch ship sudoers with the `wheel` rule commented out, so `admin_group` is not set for them.
- SUSE 16 and Tumbleweed have no log service in their default patterns, so their log files are not set.
- Debian 12 and 13 list `rsyslog` as optional, so their log files are not set.

## Older releases not verified

No image of these releases was checked, and most vendor pages could not be read by the tool used.
Their values are carried over from the design and are not confirmed.

| Releases | Confirmed from vendor documentation |
|---|---|
| Debian 7 to 11 | Nothing |
| Ubuntu 14.04 | Upstart |
| Ubuntu 16.04 to 20.04, 24.10, 25.04 | Nothing |
| Ubuntu 25.10 | `chrony` replaced `systemd-timesyncd`, from the release notes |
| RHEL 6 and 7 | Nothing |
| Fedora 40 to 42 | Nothing |
| SUSE 11 | `SuSEfirewall2` and `zypper`, from the SLES 11 SP4 release notes |
| SUSE 12 | systemd, `sshd`, `SuSEfirewall2` and `zypper`, from the SLES 12 SP5 guides |
| Alpine 3.17 to 3.21 | Nothing |

## Lifecycle

A release counts as supported while its vendor maintains it without a paid extension.
The vendor pages confirmed this for Debian 12 and 13, Ubuntu 22.04, 24.04, 26.04 and 26.10, SLES 15 and 16, and Alpine 3.22 to 3.24.
The dates for RHEL 8 to 10, Fedora 43 to 45 and openSUSE Leap could not be read.

Alpine 3.25 was released on 2026-12-03 and is not yet in the catalog.
A tag for it supplies the values that the supported Alpine releases share.
