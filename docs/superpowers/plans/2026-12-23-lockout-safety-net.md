# Audatty Lockout Safety Net Implementation Plan

Work through the tasks in order.
Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a server restore its SSH or firewall configuration by itself, unless a new login confirms the change in time.

**Architecture:** Keep server scripts, command preparation, window, badge and diagnostics in `app`.
Keep new logins and the typed answers of the server in `ssh`.
The server owns the countdown and the state, and Audatty stores nothing locally.

**Tech Stack:** Java 25, Swing, MigLayout, Apache MINA SSHD, POSIX shell, JUnit Jupiter, AssertJ, Testcontainers and Gradle, without new dependencies.

**Spec:** [Lockout Safety Net Design](../specs/2026-12-23-lockout-safety-net-design.md).

## Global constraints

- Nothing shows **Armed** or **Kept** unless a new login has read that state from the server.
- A new login never offers a host key for acceptance and never adds a pin.
- Host key checks, authentication, paste inspection and the production paste policy stay as they are.
- The root runner reads no content from `link` and follows no links there.
- Logs contain the ID, the reason and the kind of change, but no configuration, rules, command text or output.
- A message to the user and its log entry use the same reason and recovery text.
- There is no MCP access.
- Use parameterized tests by default, and keep unit tests free of real time, network and user profiles.
- Run GUI tests headless or on an isolated display, never on the user's desktop.
- Scripts run only in disposable containers during development, never on a real server.

## Before the first task

- [ ] Read `AGENTS.md`, the `audatty-swing-gui` and `java-unit-test` repository skills, and ADR 0015, 0025 and 0029.
- [ ] Refresh the AudEnv project context, the test recommendation and the container route.
- [ ] Ask the user to approve the downloads for Tasks 2 and 6 to 8.
  They need `openssh-server`, `sudo`, `ufw`, `firewalld`, `nftables` and `openrc` from distribution mirrors, on images that are already present locally.

## Conventions

| Short form | Path |
|---|---|
| `APP`, `APP_TEST`, `APP_GUI_TEST` | `app/src/main/java/cz/auderis/audatty/app`, `app/src/test/java/…/app`, `app/src/acceptanceTest/java/…/app` |
| `GUARD` | `app/src/main/resources/cz/auderis/audatty/app/guard` |
| `SSH`, `SSH_TEST`, `SSH_IT` | `ssh/src/main/java/cz/auderis/audatty/ssh`, `ssh/src/test/java/…/ssh`, `ssh/src/integrationTest/java/…/ssh` |
| `HELP` | `app/src/main/help/en` |

Commands use the compact runner, `& .\.machine_env\run-compact.ps1 <task> .\gradlew.bat …`.
Write the tests of a task first, and confirm that they fail for the expected reason.
Work on the branch `ATY-25-lockout-safety-net`, and commit each task on its own with its help and documentation.
Leave no unversioned files after a task.

## Risks to review

| Risk | Covered in |
|---|---|
| The runner follows a link that the login account placed, and changes a file as root | Task 1 |
| The countdown dies together with the session that started it | Tasks 1 and 2 |
| The confirmation and the restore both take effect | Task 1 |
| A login on a new port trusts another server | Task 3 |
| The command reached another host, but Audatty shows **Armed** | Tasks 3 and 4 |
| An unknown outcome is shown as **Kept** | Tasks 3 and 4 |
| Restoring the firewall causes the lockout | Tasks 6 to 8 |

---

## Stage 1 — SSH server

### Task 1 — Write the runner and the claim protocol

**Files:** Create `GUARD/runner.sh`, `GUARD/arm.sh`, `GUARD/restore-common.sh`, `APP_TEST/guard/GuardScriptTest.java` and `doc/adr/0033-lockout-safety-net.md`.

**Interfaces:**

```text
/var/lib/audatty-guard/ID/status   one line: audatty-guard;1;STATE;REASON;KIND;END-UPTIME;BOOT-ID
STATE                              armed | restoring | kept | restored | failed
/var/lib/audatty-guard/ID/link/    exactly one of: pending | kept | restore | restoring
```

- [ ] Add script cases that run in a container or WSL, as the snippet scripts do, with a harmless restore step:
  a missed deadline, a kept change, **Restore Now**, a restarted runner, and a failing restore step.
- [ ] Add 300 simultaneous claims and check that each has one winner.
- [ ] Add hostile cases for `link`: `restoring` or `kept` as a link to a file, to a folder and to nothing, a folder named `pending`, and an empty `link`.
  Check that no file outside `link` changes, and that an empty `link` still leads to a restore at the deadline.
- [ ] Write the runner from the prototype, but rename with `mv -T` and write results only to `status`, through a temporary file and a rename.
- [ ] Take the deadline from `/proc/uptime`, and store it once before `armed` is written.
- [ ] Write the common part of `arm.sh`: refuse a second safety net, create the folders with their owners and modes, record the boot ID, start the runner, and remove finished folders except for the last three.
  Start it with `systemd-run` and `Restart=on-failure` on systemd, with `setsid` on OpenRC, and otherwise report `GUARD_UNSUPPORTED`.
- [ ] Check that a stale `active` from before a server restart does not block a new safety net.
- [ ] Run `shellcheck` on the scripts if it is available, and the cases in Alpine and Debian.
- [ ] Write the ADR with the claim protocol, the root runner and the reasons for both.
- [ ] Run `guard-scripts` with `:app:test --tests '*GuardScriptTest'`, and commit `Add the server side of the lockout safety net`.

### Task 2 — Protect the SSH server configuration

**Files:** Create `GUARD/ssh-server.sh` and `SSH_IT/LockoutGuardIT.java`.
Modify `ssh/build.gradle` with a `lockoutGuardIntegrationTest` task and its `RequiredCases` gate.

- [ ] Add an integration fixture for each server type: Alpine with OpenRC, and one distribution with systemd as process 1.
  systemd needs `--cgroupns private` and `--security-opt writable-cgroups=true`, not a privileged container.
- [ ] Add cases, each with a real login before and after:

  | Change | Expected |
  |---|---|
  | Another port, nobody confirms | The old port works again |
  | An invalid option, `sshd` stopped | `sshd` runs again |
  | A new file in `sshd_config.d` that denies the account | The file is removed, and the account can sign in |
  | A harmless option, confirmed | It stays after the deadline |
  | `sshd -t` already fails before the start | `GUARD_BASELINE_INVALID`, and nothing starts |

- [ ] Find the active unit, `ssh` or `sshd`, on the server.
  When `ssh.socket` is active, reload the systemd units and restart the socket.
  Add a socket case on Ubuntu 24.04, because its port comes from the socket.
- [ ] Save and restore owner, mode and SELinux label, remove added files, and keep the replaced ones in `rejected`.
  Record a missing `sshd_config`, so that a restore removes one that was added.
- [ ] Report every `Include` outside the protected paths to the review.
- [ ] Confirm that an existing session survives the restart of the service on both server types.
- [ ] Run `guard-ssh-server` with `:ssh:lockoutGuardIntegrationTest --no-daemon`, and commit `Restore the SSH server configuration after a missed deadline`.

### Task 3 — Open new logins and read the state

**Files:** Create `SSH/guard/GuardLogin.java`, `SSH/guard/GuardState.java` and `SSH_TEST/guard/GuardStateTest.java`.
Modify `SSH/ApacheMinaSshConnectionSetup.java`, `SSH/SshConnectionPurpose.java`, `SSH/hostkey/HostKeyPolicy.java` and their tests.
Extend `SSH_IT/LockoutGuardIT.java`.

**Interfaces:**

```java
/** What the server said about one safety net, read through a login of its own. */
public sealed interface GuardState {
    record Armed(Duration remaining) implements GuardState {}
    record Kept() implements GuardState {}
    record Restoring() implements GuardState {}
    record Restored() implements GuardState {}
    record Failed() implements GuardState {}
    record Interrupted() implements GuardState {}
    record NotFound() implements GuardState {}
    /** The login worked or was sent, but the answer is unusable. */
    record Unknown() implements GuardState {}
}

public final class GuardLogin {
    public enum Action { READ, KEEP, RESTORE }
    /** @param fingerprint the verified host key of the session; no other key is accepted on any port */
    public GuardState run(SshConnectionParameters parameters, String fingerprint, String id, Action action,
                          BooleanSupplier permitted) throws IOException { … }
}
```

- [ ] Add parser cases for every state, a different boot ID, a different ID, an unknown version, extra lines, control characters and more than 1 KiB of output.
  Everything that is not exact gives `Unknown`.
- [ ] Add a host trust mode that accepts exactly one fingerprint for a host and port without a pin, and stores nothing.
  Check the session's key on a new port, another key on a new port, a changed key on the old port, and that the pins stay the same.
- [ ] Add the purpose `SAFETY_NET`, so that a sign-in prompt names it.
- [ ] Build the three commands from the validated ID only, with a fixed timeout.
- [ ] After `KEEP`, return `Kept` only when the server reports it in the same answer.
  A connection lost after sending gives `Unknown`.
- [ ] Find a running safety net through `active` when Audatty does not know its ID.
- [ ] Run `guard-login` with `:ssh:test --tests '*GuardStateTest' --tests '*HostKeyPolicyTest' --tests '*SshPurposeConnectionTest' --tests '*SshReviewedRouteTest' --tests '*SshHostCertificateTest'` and the integration task.
- [ ] Commit `Confirm a safety net through a new login`.

### Task 4 — Add the window, the badge and the help

**Files:** Create `APP/guard/SafetyNet.java`, `APP/guard/SafetyNetCommand.java`, `APP/gui/guard/SafetyNetDialog.java`, their tests, and `APP_GUI_TEST/SafetyNetAcceptanceTest.java`.
Modify `APP/DesktopSessionControls.java`, `APP/DesktopWindowLifecycle.java`, `APP/MainWindowFactory.java`, `APP/gui/shell/MainMenuFactory.java` and the session view that holds the environment badge.
Create `HELP/trust.safety-net.md`, and update `HELP/catalog.json`, `trust.key-enrollment.md`, `trust.host-keys.md` and `trouble.network.md`.

**Interfaces:** `SafetyNet` is the model without Swing and SSH.
It takes `GuardState` answers and a time source, and gives the state shown, the time left and the allowed actions.

- [ ] Add model cases for every row of the state table in the spec, including a failed first login, a lost answer to **Keep Change** and a passed deadline.
- [ ] Prepare one command that Bash, Zsh and fish read alike, runs through `sudo` or `doas` when the account is not root, and stays readable in the review.
  Check it with an account name that needs quoting.
- [ ] Add **Lockout Safety Net…** with the command ID `session.safety-net` for a connected session.
  Show what is saved, what a restore does, the complete command and the `restore.sh` command to write down.
- [ ] Send the command through the existing paste inspection to the session that was reviewed, and refuse when that session has reconnected.
- [ ] Run each login off the EDT with a **Cancel** button, using the sign-in of the session's profile.
  Check once after sending, on each button and once after the deadline, without polling.
- [ ] Show the badge with the time left beside the environment badge.
  Mention the running countdown when the session, the window or Audatty closes.
- [ ] After a changed port is kept, remind the operator to change the profile, and leave the profile as it is.
- [ ] Report all eight reasons through `OperationDiagnostics`, and compare the dialog text with the log entry, as `PlatformDetectionAcceptanceTest` does with `CapturedLog`.
- [ ] Write the help topic with the limits from the spec, and bind the command and the reasons to it.
- [ ] Add `SSH-WL-021` to `doc/wishlist.md`, and an entry to `doc/roadmap.md`.
- [ ] Run `guard-app` with `:app:test --tests '*SafetyNet*Test' --tests '*HelpBakerTest' --tests '*HelpCoverageTest'`, and the dialog test on an isolated display.
- [ ] Commit `Add the lockout safety net to sessions`.

### Task 5 — Support sessions over a reviewed route

**Files:** Modify `SSH/ApacheMinaSshConnectionSetup.java`, `SSH/guard/GuardLogin.java`, `APP/DesktopSessionControls.java` and their tests.

A session over a route does not keep the sign-in of its hops.
Until this task is done, the menu entry explains that a direct connection is needed.

- [ ] Add integration cases with one bastion: read, keep, a missed deadline and a changed bastion key.
- [ ] Open each login through the existing route review, so that no hop credentials are kept between checks.
- [ ] Apply a changed port to the destination only, and keep the fingerprint checks of every hop.
- [ ] Update the help topic, run the affected tests, and commit `Use the lockout safety net over a bastion`.

---

## Stage 2 — Firewall

Each manager is offered in the window only after its own container cases pass.
The containers get `NET_ADMIN` for their own network only, and never the host network.

Every task here covers the same cases:

| Case | Expected |
|---|---|
| A rule blocks new SSH connections, nobody confirms | New logins work again |
| The firewall was inactive and is turned on without an SSH rule | It is inactive again |
| A rule is added and confirmed | It stays after the deadline |
| The current state cannot be loaded again | `GUARD_BASELINE_INVALID`, and nothing starts |

### Task 6 — Protect nftables

**Files:** Create `GUARD/firewall-nftables.sh`, extend `SSH_IT/LockoutGuardIT.java`, the window and the help.

- [ ] Save the ruleset and its configuration file, and check the saved ruleset with `nft -c`.
- [ ] Refuse rulesets with `xt` extensions, and servers where only the older iptables tools manage the rules.
- [ ] Restore in one transaction, and check that no moment without rules occurs.
- [ ] Name tables of Docker, fail2ban and Kubernetes in the review, because a restore drops their newer rules.
- [ ] Commit `Protect nftables rules with the lockout safety net`.

### Task 7 — Protect ufw

**Files:** Create `GUARD/firewall-ufw.sh`, extend the same tests, window and help.

- [ ] Save `/etc/ufw`, `/etc/default/ufw` and whether ufw is active.
- [ ] Restore the files, then enable or disable ufw to match.
- [ ] Commit `Protect ufw rules with the lockout safety net`.

### Task 8 — Protect firewalld

**Files:** Create `GUARD/firewall-firewalld.sh`, extend the same tests, window and help.

- [ ] Save `/etc/firewalld` and whether firewalld runs.
- [ ] Compare the runtime and permanent rules of all zones, and refuse to start when they differ.
  The recovery text names `firewall-cmd --runtime-to-permanent`.
- [ ] Restore the files, then reload completely or stop firewalld to match.
- [ ] Commit `Protect firewalld rules with the lockout safety net`.

---

## Final verification

- [ ] Run `:ssh:test` and `:app:test` completely, because the change touches the shared connection setup.
- [ ] Run `:ssh:integrationTest`, `:ssh:sudoCompanionIntegrationTest` and `:ssh:lockoutGuardIntegrationTest`.
- [ ] Run the affected dialog tests on isolated displays, split into parallel halves.
- [ ] Walk through the main path in the real window in Xvfb against a container: start, break the port, see the failed test, wait for the restore, then repeat and keep.
- [ ] Review the root scripts and the host trust mode once more for security, separately from the tests.
- [ ] Compare the behavior with every section of the spec, and list each remaining gap in it.
- [ ] Set the spec to implemented, and fast-forward `main` when the user agrees.
