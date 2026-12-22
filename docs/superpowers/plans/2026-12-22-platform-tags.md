# Audatty Platform Tags Implementation Plan

Work through the tasks in order.
Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a tag state the Linux distribution of its servers, and use that in snippets and input sequences, with raw values and detection on request.

**Architecture:** Keep the platform catalog, platform choice and variable priority in `settings`.
Keep expression rendering, sequence expansion and dialogs in `app`.
Add one fixed probe with a strict parser in `ssh`.

**Tech Stack:** Java 25, Swing, MigLayout, Apache MINA SSHD, Jackson, JUnit Jupiter, AssertJ and Gradle, without new dependencies.

**Spec:** [Platform Tags Design](../specs/2026-12-22-platform-tags-design.md).

## Global constraints

- `ssh` does not depend on `settings` or on platform names.
  The probe returns a plain value, and `app` maps it with the catalog.
- Paste inspection, the paste policy, host key checks and the probe permission stay as they are.
- Logs contain reasons, platform IDs and variable names, but no variable values, command text or probe output.
- A message to the user and its log entry use the same reason and recovery text.
- An unknown or malformed platform never prevents the settings from loading.
- Use parameterized tests by default, and keep them free of real time, network and user profiles.
- Run GUI tests headless or on an isolated display.
  A check that needs the user's desktop gets at most one run for the whole plan.

## Before the first task

- [ ] Read `AGENTS.md`, the `audatty-swing-gui` and `java-unit-test` repository skills, and ADR 0015, 0023 and 0029.
- [ ] Refresh the AudEnv project context and the test recommendation.
- [ ] Settle the uncommitted help changes in the checkout first.
  When this plan was written, `catalog.json`, `probe.connection.md` and `probe.canary.md` had unrelated edits, and this plan changes the same files.
  If they are still open, stage only the hunks of the current task.

## Conventions

Paths are relative to the repository.

| Short form | Path |
|---|---|
| `APP`, `APP_TEST`, `APP_GUI_TEST` | `app/src/main/java/cz/auderis/audatty/app`, `app/src/test/java/…/app`, `app/src/acceptanceTest/java/…/app` |
| `SETTINGS`, `SETTINGS_TEST` | `settings/src/main/java/cz/auderis/audatty/settings`, `settings/src/test/java/…/settings` |
| `SSH`, `SSH_TEST` | `ssh/src/main/java/cz/auderis/audatty/ssh`, `ssh/src/test/java/…/ssh` |
| `HELP` | `app/src/main/help/en` |

Commands use the compact runner, which keeps the full log and prints `ok task=<name> log=<path>`.
Write the tests of a task first, and confirm that they fail for the expected reason before implementing.
Commit each task on its own with the current ticket prefix, together with its help and documentation.

## Risks to review

| Risk | Covered in |
|---|---|
| A missing raw value turns `sudo <command> nginx` into `sudo nginx` | Task 1 |
| Text from an imported source is inserted raw | Task 1 |
| Editing a tag's color or notifications drops its platform | Task 2 |
| Two platforms on one profile mix their values, or a random tag ID decides | Task 3 |
| A wrong value is supplied for a missing or unknown version | Tasks 2 and 6 |
| Typed text is expanded a second time | Task 7 |
| Detection changes the wrong profile or removes other settings of a replaced tag | Task 9 |

---

## Stage 1 — Unquoted values

### Task 1 — Add `@R` to snippet expressions

**Files:** Modify `APP/snippets/SnippetExpressions.java` and `APP_TEST/snippets/SnippetExpressionsTest.java`.
Extend `APP_TEST/gui/editor/GenericSnippetPresetsTest.java` and its `verify-generic-snippets.py` fixture.
Create `doc/adr/0031-raw-snippet-values.md`.
Update `HELP/ref.snippet-variables.md`, `HELP/input.variables.md` and `doc/components/app/server-snippets.md`.

**Interfaces:** `expand(…)` returns `Expansion(String text, boolean raw)` instead of a string.
`render(…)` keeps its signature and quotes every expansion that is not raw.

- [x] Add parameterized cases for each row of the operator table in the spec.

  ```java
  @ParameterizedTest
  @CsvSource(nullValues = "UNSET", textBlock = """
          # expression,          value,              rendered
          @@{cmd@R}@@,           apt-get install,    apt-get install
          @@{cmd@R}@@,           '',                 ''
          @@{cmd@R:-ls -l}@@,    UNSET,              ls -l
          @@{cmd@R:-ls -l}@@,    '',                 ls -l
          @@{cmd@R-ls -l}@@,     UNSET,              ls -l
          @@{cmd@R-ls -l}@@,     '',                 ''
          @@{cmd@R-}@@,          UNSET,              ''
          @@{cmd@R}@@,           ~/logs/*.log,       ~/logs/*.log
          @@{cmd@R}@@,           @@{other}@@,        @@{other}@@
          """)
  void insertsRawValuesWithoutQuotes(String expression, String value, String rendered) { … }
  ```

- [x] Add failure cases.

  | Expression | Value | Reason |
  |---|---|---|
  | `@@{cmd@R}@@`, `@@{cmd@R?}@@`, `@@{cmd@R:?}@@` | Unset | `REQUIRED_SNIPPET_VARIABLE` |
  | `@@{cmd@R:?}@@` | Empty | `REQUIRED_SNIPPET_VARIABLE` |
  | `@@{audatty_host@R}@@`, also with a default | Any | `RAW_BUILT_IN_VARIABLE` |
  | `@@{cmd@R@U}@@`, `@@{cmd@Q@R}@@`, `@@{cmd@Rx}@@` | Any | `INVALID_SNIPPET_EXPRESSION` |

  Check that no message contains the value.
- [x] Run `& .\.machine_env\run-compact.ps1 raw-red .\gradlew.bat :app:test --tests '*SnippetExpressionsTest'` and confirm that `@R` is reported as unsupported.
- [x] Parse `@R` before the other operators, then accept only an empty rest, `?`, `:?`, `-text` or `:-text`.
  Treat a plain `@R` as `@R?`.
  Reject `@R` on every name with the `audatty_` prefix, after the existing check for unknown built-in names.
- [x] Extend the generic fixture so that a raw value with several words reaches the command as separate arguments through Bash, Zsh and fish.
- [x] Write the ADR with the reason for raw values, the strict default and the exclusion of `audatty_` variables.
  Update the help and component documentation, with the warning that a raw value is code.
- [x] Run `& .\.machine_env\run-compact.ps1 raw-values .\gradlew.bat :app:test --tests '*SnippetExpressionsTest' --tests '*GenericSnippetPresetsTest' --tests '*ServerSnippetsTest' --tests '*SnippetInstall*Test' --tests '*HelpBakerTest' --tests '*HelpCoverageTest'`.
- [x] Run the Linux shell cases in WSL or a container, because they are skipped on Windows.
- [x] Commit `Insert snippet variables without quotes on request`.

---

## Stage 2 — Platform and variables

### Task 2 — Add the platform to tags and create the catalog

**Files:** Create `SETTINGS/TagPlatform.java`, `SETTINGS/PlatformCatalog.java` and `SETTINGS_TEST/PlatformCatalogTest.java`.
Modify `SETTINGS/TagDefinition.java`, `APP/ConnectionOrganizationDesktop.java` and `APP/gui/connection/ConnectionTagDialog.java`.
Extend `SETTINGS_TEST/SettingsJsonMapperTest.java`, `OrganizationSettingsTest.java` and `ApplicationSettingsStoreTest.java`.

**Interfaces:**

```java
/** Stored as written, so that unknown values survive a load and save. */
public record TagPlatform(String id, String version) {}

public record TagDefinition(String id, String label, String color,
                            SessionAttentionSettings notifications, TagPlatform platform) {
    public TagDefinition withPresentation(String label, String color) { … }
    public TagDefinition withNotifications(SessionAttentionSettings notifications) { … }
    public TagDefinition withPlatform(TagPlatform platform) { … }
}

public final class PlatformCatalog {
    public enum Platform { DEBIAN, UBUNTU, RHEL, FEDORA, SUSE, ALPINE, ARCH }
    public enum VersionState { KNOWN, MISSING, UNKNOWN, MALFORMED }
    public static Optional<Platform> find(String id) { … }
    public static VersionState versionState(TagPlatform platform) { … }
    public static String label(TagPlatform platform) { … }
    public static Map<String, String> values(TagPlatform platform) { … }
}
```

- [x] Add settings cases for a round trip, a file without a platform, an unknown ID, a malformed version and a blank ID.
  Each loads, and each saves the platform as it was.
- [x] Add a case for each `with…` method that keeps every other field.
  Remove the four-argument constructor, so that no caller can drop the platform by accident.
  `SettingsJsonMapperTest` and `NotificationPolicyResolutionTest` use it and need the new form.
- [x] Add catalog cases.

  | Platform | Expected |
  |---|---|
  | `rhel` without a version | `platform_service_manager` is `systemd` and `platform_pkg` is `dnf` |
  | `rhel` 6 | `upstart`, `service` and `yum install` |
  | `debian` without a version | `platform_auth_log` is absent |
  | `debian` 11 | `platform_auth_log` is `/var/log/auth.log` |
  | A release newer than the catalog | The same values as without a version, and `platform_version` from the tag |
  | An unknown ID or malformed version | No values |

- [x] Add one test over the whole catalog.
  Every name has the `platform_` prefix, and every value passes `ScopedSnippetVariables.validate`.
  Every value is a single word, except `platform_pkg_install` and `platform_pkg_refresh`, which contain only letters, digits, hyphens and single spaces.
- [x] Run `& .\.machine_env\run-compact.ps1 platform-red .\gradlew.bat :settings:test --tests '*PlatformCatalogTest'` and confirm that the types are missing.
- [x] Implement the catalog as explicit releases with a flag for supported ones.
  Compute the values without a version as those that all supported releases share.
  Do not read the current date.
- [x] Add **Platform** and **Version** to the tag dialog, with the version disabled for Arch and for no platform.
  Suggest a label only while the user has not typed one.
  Show an unrecognized platform as stored, and keep it unless the user changes it.
- [x] Run `& .\.machine_env\run-compact.ps1 platform-settings .\gradlew.bat :settings:test :app:compileJava :app:compileAcceptanceTestJava`.
- [x] Commit `Add a platform to connection tags`.

### Task 3 — Choose the platform of a profile

**Files:** Create `SETTINGS/PlatformChoice.java` and `SETTINGS_TEST/PlatformChoiceTest.java`.
Modify `SETTINGS/OrganizationSettings.java`.

**Interfaces:**

```java
public record PlatformChoice(Status status, TagPlatform platform, List<String> tagIds) {
    public enum Status { NONE, RESOLVED, AMBIGUOUS, UNRECOGNIZED }
    public Map<String, String> values() { … }
}

// OrganizationSettings
public PlatformChoice platform(ProfileIdentity profile, List<GroupIdentity> rootToParent) { … }
```

- [x] Add parameterized cases that use tag IDs in both alphabetical orders, so that an ID can never decide.

  | Tags on the profile | Result |
  |---|---|
  | None, or no profile | `NONE` |
  | Debian on the profile, RHEL on a group | Debian |
  | Alpine on the closer group, SUSE on the farther one | Alpine |
  | A tag without a platform whose parent tag has Ubuntu | Ubuntu |
  | Debian and Ubuntu at one rank | Ubuntu |
  | RHEL and RHEL 9 at one rank | RHEL 9 |
  | RHEL 8 and RHEL 9 at one rank | `AMBIGUOUS` with both tags |
  | Debian and Alpine at one rank | `AMBIGUOUS` with both tags |
  | An unknown platform closer than Debian | `UNRECOGNIZED`, without a fallback to Debian |

- [x] Split the ranking in `rankedProfileTags` so that both methods share the computed ranks.
  Keep the order that input sequences and notifications use today, and rely on their existing tests to prove it.
- [x] Run `& .\.machine_env\run-compact.ps1 platform-choice .\gradlew.bat :settings:test`.
- [x] Commit `Choose one platform for a connection from its tags`.

### Task 4 — Add the platform to variable resolution

**Files:** Modify `SETTINGS/ScopedSnippetVariables.java`, `APP/DesktopSnippetVariables.java`, `APP/SnippetVariablesDesktopEditor.java`, `APP/DesktopConnectionBindings.java` and `APP/gui/config/SnippetVariablesPanel.java`.
Modify `APP/gui/editor/ServerSnippets.java` and `ServerSnippetDialog.java`.
Extend `SETTINGS_TEST/ScopedSnippetVariablesTest.java` and `APP_GUI_TEST/ServerSnippetDialogAcceptanceTest.java`.

**Interfaces:**

```java
public enum Origin { SCOPE, DOTENV, PLATFORM }

/** The scope is present only for {@link Origin#SCOPE}. */
public record Effective(String value, Origin origin, Scope scope) {}
```

`ServerSnippets.Context` gains a platform description.
Keep its present constructor for a context without a platform.

- [x] Add a case for each neighbouring pair in the priority: connection, group, tag, `.env`, platform, application.
  Include an empty value that wins, an application value that fills a gap, an imported host with an overlay, and a connection without a saved profile.
- [x] Insert the platform between `.env` and the application, and replace the null scope with the origin.
- [x] Show the origin in the connection editor, for example `Platform · Ubuntu 24.04`.
  Rename the column **Saved scope** to **Source**.
  Above the table, show the platform and its tag, or why there is none.
- [x] In the **Snippet Variables** tab of a tag, add the values of its platform that the tag itself does not set.
- [x] Show the platform in the snippet picker, also when it is ambiguous or unrecognized.
- [x] Report `PLATFORM_AMBIGUOUS` and `PLATFORM_UNRECOGNIZED` through `OperationDiagnostics` when values are shown or used, with the names of the tags on screen and only the reason in the log.
- [x] Run `& .\.machine_env\run-compact.ps1 platform-variables .\gradlew.bat :settings:test :app:test --tests '*ServerSnippetsTest' --tests '*SnippetInstall*Test' --tests '*GenericSnippetPresetsTest'`.
- [x] Commit `Supply snippet variables from the platform of a connection`.

### Task 5 — Add the service snippets and documentation

**Files:** Create `service-status.sh` and `service-restart.sh` in `app/src/main/resources/cz/auderis/audatty/app/gui/editor/snippets`, and add them to `catalog.index` as `GENERIC` with the type `variables`.
Extend `APP_TEST/gui/editor/ServerSnippetsTest.java` and `SnippetInstallCatalogTest.java`.
Create `doc/adr/0032-platform-tags.md`.
Update `HELP/conn.tags.md`, `input.variables.md`, `ref.snippet-variables.md`, `ref.snippets.md` and `catalog.json`.
Update `doc/configuration/options.md`, `doc/components/settings/README.md` and `doc/components/app/server-snippets.md`.

- [x] Add cases for each service manager with the expected command and argument order.
  Without `service_name` or a platform, rendering stops with `REQUIRED_SNIPPET_VARIABLE`.
- [x] Write both snippets without `install-type`, so that the installation wizard does not offer them.

  ```sh
  if [ "$(id -u)" -ne 0 ] && command -v sudo >/dev/null 2>&1; then as_root=sudo; else as_root=; fi
  case @@{platform_service_manager:?}@@ in
    systemd) $as_root systemctl restart @@{service_name:?}@@ ;;
    openrc)  $as_root rc-service @@{service_name:?}@@ restart ;;
    *)       $as_root service @@{service_name:?}@@ restart ;;
  esac
  ```

  Use `--no-pager` for the status on systemd.
- [x] Write the ADR with the platform layer, the rule for missing versions and the reason for using tags.
- [x] Update the help and documentation, including the number of built-in snippets, the new priority and the limits after `ssh` or inside a container.
  Bind `problem.PLATFORM_AMBIGUOUS` and `problem.PLATFORM_UNRECOGNIZED` to `conn.tags`.
- [x] Run `& .\.machine_env\run-compact.ps1 platform-docs .\gradlew.bat :app:test --tests '*ServerSnippetsTest' --tests '*SnippetInstallCatalogTest' --tests '*HelpBakerTest' --tests '*HelpCoverageTest'`.
- [x] Commit `Add service snippets that follow the platform`.

### Task 6 — Verify the catalog values

This task must be complete before a release contains stage 2.
Downloading container images needs the user's approval first.

**Files:** Create `doc/components/settings/platforms.md`.
Modify `SETTINGS/PlatformCatalog.java` and its test where a value proves wrong.

- [x] List the releases to support, and confirm from each vendor which ones still receive standard or community long-term maintenance.
  The dates of Fedora 44 and 45 and openSUSE Leap 16.0 come from a web search, because the vendor pages could not be read.
- [x] Check each value on each supported release in a container or virtual machine, after installing the package that owns it.
  Check service names as unit or init files, files after installing the log service, and commands by running their help.
- [x] Settle `platform_auth_log`, `platform_syslog` and `platform_admin_group` for SUSE 16.
- [x] Check legacy releases against vendor documentation where no usable image exists.
- [x] Record the release, method and date for each value, and remove each value that cannot be confirmed.
- [x] Update the table in the spec and in `ref.snippet-variables` if a value changed.
- [x] Commit `Verify the platform values on supported releases`.

---

## Stage 3 — Input sequences

### Task 7 — Expand variables in input sequences

**Files:** Create `APP/SequenceTemplate.java` and `APP_TEST/SequenceTemplateTest.java`.
Modify `APP/ProcedureParameters.java`, `APP/snippets/SnippetExpressions.java`, `APP/InputSequenceDialog.java`, `APP/InputSequenceDesktop.java` and `APP/DesktopSnippetVariables.java`.
Extend `APP_TEST/ProcedureParametersTest.java` and `APP_GUI_TEST/InputSequenceDraftAcceptanceTest.java`.
Update `HELP/input.sequences.md`, `HELP/ref.snippet-variables.md`, `HELP/catalog.json` and `doc/configuration/options.md`.

**Interfaces:**

```java
/** One parsed sequence. Parameters inside a variable expression are plain text. */
final class SequenceTemplate {
    static SequenceTemplate parse(String text) { … }
    List<ProcedureParameters.Parameter> parameters() { … }
    String expand(Map<String, String> typed, Map<String, String> variables, Set<String> builtIns)
            throws SnippetFailure { … }
}
```

`SnippetExpressions` offers its expansion to this class with a mode in which an unset variable stops with `SEQUENCE_VARIABLE_UNSET`.

- [x] Add parameterized cases.

  | Sequence | Expected |
  |---|---|
  | `systemctl status @@{platform_ssh_unit}@@` on Debian | `systemctl status 'ssh'` |
  | `sudo @@{platform_pkg_install@R:?}@@ ${word:package}` on Debian with `nginx` | `sudo apt-get install nginx` |
  | A plain, `@U`, `@R`, `?` or `:?` expression with an unset variable | `SEQUENCE_VARIABLE_UNSET` |
  | `@@{name:-text}@@` with an unset variable | `'text'` |
  | A typed value `@@{platform_id}@@` for `${text:value}` | The typed text, quoted |
  | A variable whose value is `${word:x}` | The text as it is, and no question for `x` |
  | `\@@{name}@@` | `@@{name}@@` |
  | `@@{audatty_shell}@@` | Rejected with a message that names it |
  | A sequence without expressions | The same result as today |

- [x] Implement one scan for both syntaxes, and keep the present limits for length and number of parameters.
- [x] Resolve the variables from the profile of the target session, without `.env`, when the review starts.
  Keep the existing check that the target and the sequence are still current before sending.
- [x] Leave sensitive sequences unexpanded.
- [x] Show the platform in **Review Procedure**.
  Stop before the parameter questions when a variable is unset, and name the variable and where to set it.
- [x] Update the help and documentation, and bind `problem.SEQUENCE_VARIABLE_UNSET` to `input.sequences`.
- [x] Run `& .\.machine_env\run-compact.ps1 sequence-variables .\gradlew.bat :app:test --tests '*SequenceTemplateTest' --tests '*ProcedureParametersTest' --tests '*SnippetExpressionsTest' --tests '*SavedSensitiveSequenceSendTest' --tests '*HelpBakerTest' --tests '*HelpCoverageTest' :app:compileAcceptanceTestJava`.
- [x] Commit `Use snippet variables in input sequences`.

---

## Stage 4 — Detection

### Task 8 — Add the platform probe

**Files:** Modify `SSH/probe/StandardProbeCatalog.java` and `SSH_TEST/probe/StandardProbeCatalogTest.java`.
Update `HELP/probe.connection.md` and `HELP/probe.canary.md`.

- [x] Add parsing cases for a probe with the ID `platform-release`, the command `cat /etc/os-release` and the field `release`.

  | Output | Field |
  |---|---|
  | `ID="rocky"` and `VERSION_ID="9.4"` | `rocky 9.4` |
  | `ID=arch` without `VERSION_ID` | `arch` |
  | `ID='debian'` with other lines before and after | `debian` with its version |
  | `ID` given twice | The last one |
  | No `ID` | None |
  | A value with a space, `$(…)`, a control character or more than 64 characters | None |
  | More than 2048 bytes | None |

  Check that a missing file gives exit code 1 and no observation.
- [x] Reduce the output to one value in the parser, as `serviceState` does, and keep nothing else.
- [x] Confirm that the probe appears in Connection Probes, Canary Probes and `probes.list`, and that the existing MCP permission still applies.
- [x] Update the probe tables in both help topics.
- [x] Run `& .\.machine_env\run-compact.ps1 platform-probe .\gradlew.bat :ssh:test --tests '*StandardProbeCatalogTest' :app:test --tests '*CanaryProbeRunTest' --tests '*ProbeMcpOperationsTest' --tests '*HelpBakerTest' --tests '*HelpCoverageTest'`.
- [x] Commit `Add a probe for the Linux distribution`.

### Task 9 — Detect the platform and offer a tag

**Files:** Create `APP/PlatformDetection.java`, `APP/gui/connection/PlatformDetectionDialog.java` and `APP_TEST/PlatformDetectionTest.java`.
Modify `SETTINGS/PlatformCatalog.java`, `APP/ConnectionOrganizationDesktop.java`, `APP/DesktopOperatorTools.java`, `APP/DesktopMenuActions.java`, `APP/MainWindowFactory.java` and `APP/gui/shell/MainMenuFactory.java`.
Update `HELP/conn.tags.md` and `HELP/catalog.json`.

**Interfaces:**

```java
// PlatformCatalog
public static Optional<TagPlatform> fromRelease(String id, String versionId) { … }

/** Decides what to offer. It has no Swing and no SSH. */
final class PlatformDetection {
    sealed interface Offer {
        record Matches(TagPlatform platform) implements Offer {}
        record Assign(TagPlatform platform, List<TagDefinition> candidates, List<TagDefinition> replaced) implements Offer {}
        record Bind(TagPlatform platform, TagDefinition tag) implements Offer {}
        record Manual(String reason) implements Offer {}
    }
    static Offer offer(String release, PlatformChoice current, OrganizationSettings organization, ProfileIdentity profile) { … }
}
```

- [x] Add catalog cases for every row of the detection table in the spec, such as `rocky 9.4` to RHEL family 9, `alpine 3.20.3` to Alpine 3.20 and `linuxmint 22` to none.
- [x] Add offer cases for every result in the spec: a match, no platform yet, a different platform assigned directly, a different one from a group, a tag with the suggested label but no platform, and an unsupported distribution.
  When several platform tags are assigned directly, the offer replaces all of them.
- [x] Add **Connections → Tags → Detect Platform…** with the command ID `tags.detect-platform`, enabled as Connection Probes is.
- [x] Run the probe through the existing executor and connection parameters, off the EDT, with a **Cancel** button.
- [x] Show the detected platform, the current one with its tag, and the exact change.
  For a replaced tag, list its input sequences, variables and notifications that the profile would lose.
  For **Bind**, show how many profiles and groups the tag affects.
- [x] Save only after approval, in one settings change that contains the new tag and all membership edits.
  Before saving, check that the profile and the organization are still the reviewed ones, and otherwise report `PLATFORM_TARGET_CHANGED`.
- [x] Report `PLATFORM_DETECTION_FAILED` and `PLATFORM_NOT_SUPPORTED` with a way to choose the platform by hand.
- [x] Update the help, and bind the new command and the three reasons to `conn.tags`.
- [x] Run `& .\.machine_env\run-compact.ps1 platform-detection .\gradlew.bat :settings:test :app:test --tests '*PlatformDetectionTest' --tests '*HelpBakerTest' --tests '*HelpCoverageTest' :app:compileAcceptanceTestJava`.
- [x] Commit `Detect the platform of a connection and offer a tag`.

---

## Final verification

- [x] Run `& .\.machine_env\run-compact.ps1 platform-all .\gradlew.bat :settings:test :ssh:test :app:test`.
  The change spans three modules and their shared settings, so their complete unit tests are justified.
- [x] Run the probe once against a container through the SSH integration tests, if a suitable image is already available.
- [x] Run the affected Swing acceptance tests on an isolated display: `*ServerSnippetDialogAcceptanceTest`, `*InputSequenceDraftAcceptanceTest` and `*ConnectionTreeTagsAcceptanceTest`.
  If no isolated display is available, leave them pending and say so.
- [x] Check the main path by hand in an isolated profile: tag a group, see the values and their source, send a sequence, detect a mismatch and replace the tag.
  Done as a scripted walkthrough of the real window in Xvfb, not by a person.
- [x] Load settings with a platform in the previous Audatty version, and confirm that it starts and only drops the platform when it saves.
- [x] Compare the finished behavior with every section of the spec, then set its status to implemented.
