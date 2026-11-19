"""Exercise Java-generated foreground commands in disposable real Unix PTYs."""
import argparse
import base64
import hashlib
import os
from pathlib import Path
import pty
import re
import select
import shutil
import signal
import subprocess
import tempfile
import time
import concurrent.futures
import fcntl

FRAME = re.compile(rb"\x1b\](8248;[^\x07\x1b]*)\x07")


class Shell:
    def __init__(self, home, shell, scratch):
        self.pid, self.fd = pty.fork()
        if self.pid == 0:
            os.chdir(home)
            os.environ.update(HOME=str(home), TMPDIR=str(scratch), TERM="xterm", HISTFILE="/dev/null")
            for key in ("BASH_ENV", "ENV", "ZDOTDIR", "XDG_CONFIG_HOME", "TMUX", "TMUX_PANE"):
                os.environ.pop(key, None)
            flags = {"bash": ["--noprofile", "--norc", "-i"], "zsh": ["-f", "-i"], "fish": ["--no-config", "--private", "--interactive"]}
            os.execv(shutil.which(shell), [shell] + flags[shell])
        os.set_blocking(self.fd, False)
        self.bracketed = False
        startup = self.run("printf '\\036ready\\037'", lambda data: b"\x1eready\x1f" in data)
        self.bracketed = b"\x1b[?2004h" in startup

    def run(self, command, complete):
        encoded = command.encode()
        pending = (b"\x1b[200~" + encoded + b"\x1b[201~\r") if self.bracketed else encoded + b"\r"
        data = b""
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            readable, writable, _ = select.select([self.fd], [self.fd] if pending else [], [], .1)
            if writable:
                try:
                    written = os.write(self.fd, pending[:1024])
                    pending = pending[written:]
                except BlockingIOError:
                    pass
            if readable:
                try:
                    data += os.read(self.fd, 65536)
                except BlockingIOError:
                    continue
                except OSError:
                    break
                if not pending and complete(data):
                    return data
        raise AssertionError("No completion: " + repr(data[-2000:]))

    def close(self):
        os.kill(self.pid, signal.SIGKILL)
        os.waitpid(self.pid, 0)
        os.close(self.fd)


def frames(data):
    return [match.group(1).decode().split(";") for match in FRAME.finditer(data)]


def phase_done(data):
    return any(f[8] in ("inspection-end", "failure", "end") for f in frames(data))


def complete_results(reviewed, applied):
    expected = {(f[7], f[9]) for f in frames(reviewed) if f[8] == "effect"}
    actual = [(f[7], f[9]) for f in frames(applied) if f[8] == "effect-result"]
    assert len(actual) == len(set(actual)) and set(actual) == expected, (expected, actual)
    assert any(f[8] == "end" for f in frames(applied))


def replace_runner(command, before, after):
    return command.replace(base64.b64encode(before.encode()).decode(), base64.b64encode(after.encode()).decode()).replace(
        hashlib.sha256(before.encode()).hexdigest(), hashlib.sha256(after.encode()).hexdigest())


def custom(generated, shell, case):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder)
        with tempfile.TemporaryDirectory(dir="/dev/shm" if case == "noexec" else folder) as scratch:
            tty = Shell(home, shell, scratch)
            try:
                discovery = tty.run((generated / "discovery.txt").read_text(), phase_done)
                context = next(f for f in frames(discovery) if f[8] == "context")
                fingerprint = bytes.fromhex(context[13]).decode()
                prefix = "alias-" if case == "alias" else "custom-"
                if case == "alias":
                    (home / "alias").symlink_to(home, target_is_directory=True)
                before = (generated / (prefix + "runner.sh")).read_text()
                after = before.replace("b" * 64, fingerprint)
                if case == "hardlink":
                    (home / "custom-fixture").write_text("original")
                    os.link(home / "custom-fixture", home / "other-name")
                    after = after.replace("effect fixture create", "effect fixture replace")
                if case in ("current", "skipped"):
                    after = after.replace('printf installed >"$HOME/custom-fixture"', ':').replace('result fixture installed', 'result fixture ' + case)
                if case == "partial":
                    after = after.replace('inspect) printf retained', 'inspect) audatty-install-report effect second create "$HOME/second" "Second effect"; printf retained')
                    after = after.replace('result fixture installed', 'result fixture installed; exit 1')
                command = replace_runner((generated / (prefix + "inspect.txt")).read_text(), before, after)
                if case == "changed-context":
                    command = command.replace('AUDATTY_CALLER_PID=$PPID;', 'AUDATTY_CALLER_PID=1;')
                inspected = tty.run(command, phase_done)
                if case in ("noexec", "changed-context", "alias", "hardlink"):
                    expected = {"noexec": "prerequisite", "changed-context": "target_changed", "alias": "conflict", "hardlink": "unsafe_path"}[case]
                    assert any(f[8:] == ["failure", expected] for f in frames(inspected)), frames(inspected)
                    if case == "hardlink": assert (home / "custom-fixture").read_text() == "original"
                    else: assert not (home / "custom-fixture").exists()
                else:
                    assert not any(f[8] == "failure" for f in frames(inspected)), frames(inspected)
                    apply = replace_runner((generated / "custom-apply.txt").read_text(), before, after).replace("a" * 64, frames(inspected)[-1][-1])
                    result = tty.run(apply, phase_done)
                    if case == "partial":
                        assert any(f[8:] == ["effect-result", "fixture", "installed"] for f in frames(result))
                        assert any(f[8] == "failure" for f in frames(result))
                    else:
                        assert not any(f[8] == "failure" for f in frames(result)), frames(result)
                        complete_results(inspected, result)
                        if case in ("current", "skipped"):
                            assert any(f[8:] == ["result", case] for f in frames(result)), frames(result)
                        else:
                            assert (home / "custom-fixture").read_text() == "installed"
                print("PASS", shell, "custom-" + case)
            finally:
                tty.close()


def concurrency(generated, shell):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder)
        scratch = [home / "one", home / "two"]
        for path in scratch:
            path.mkdir()
        terminals = [Shell(home, shell, path) for path in scratch]
        try:
            before = (generated / "pair-runner.sh").read_text()
            after = before.replace("12345678123412341234123456789abc", "22345678123412341234123456789abc")
            # Reverse the two add_item calls while preserving their complete literal bodies.
            calls = re.search(r'pack_items\(\) \{\n(.*?)\n\}\n', after, re.S)
            split = calls.group(1).index('    add_item', 4)
            reversed_calls = calls.group(1)[split:] + '\n' + calls.group(1)[:split].rstrip()
            after = after[:calls.start(1)] + reversed_calls + after[calls.end(1):]
            inspect = (generated / "pair-inspect.txt").read_text()
            second = replace_runner(inspect, before, after).replace("12345678123412341234123456789abc", "22345678123412341234123456789abc")
            reviews = [terminals[0].run(inspect, phase_done), terminals[1].run(second, phase_done)]
            assert all(not any(f[8] == "failure" for f in frames(r)) for r in reviews)
            first_apply = (generated / "pair-apply.txt").read_text().replace("a" * 64, frames(reviews[0])[-1][-1])
            second_apply = replace_runner((generated / "pair-apply.txt").read_text(), before, after).replace(
                "12345678123412341234123456789abc", "22345678123412341234123456789abc").replace("a" * 64, frames(reviews[1])[-1][-1])
            with concurrent.futures.ThreadPoolExecutor(2) as pool:
                pending = [pool.submit(terminals[0].run, first_apply, phase_done), pool.submit(terminals[1].run, second_apply, phase_done)]
                results = [frames(f.result()) for f in pending]
            assert sum(any(f[8] == "end" for f in result) for result in results) == 1, results
            assert sum(any(f[8:] == ["failure", "target_changed"] for f in result) for result in results) == 1, results
            assert (home / "Report file").read_text() == "fixture café\n"
            assert (home / "Second file").read_text() == "second fixture\n"
            print("PASS", shell, "concurrency-opposite-order-distinct-scratch")
        finally:
            for terminal in terminals:
                terminal.close()


def lifecycle(generated, shell, case):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder); scratch = home / "scratch"; scratch.mkdir()
        tty = Shell(home, shell, scratch)
        try:
            script = (generated / "runner.sh").read_text()
            inspect = (generated / "inspect.txt").read_text()
            apply = (generated / "apply.txt").read_text()
            if case == "expiry-lock":
                revised = script.replace('expires + 600', 'expires + 2')
                assert revised != script
                inspect = replace_runner(inspect, script, revised)
                apply = replace_runner(apply, script, revised)
            reviewed = tty.run(inspect, phase_done)
            assert not any(f[8] == "failure" for f in frames(reviewed)), frames(reviewed)
            apply = apply.replace("a" * 64, frames(reviewed)[-1][-1])
            stage = scratch / (".audatty-install-" + str(os.getuid())) / "12345678123412341234123456789abc-1"
            if case == "helper":
                (stage / "work/bin/audatty-install-report").write_text("changed helper")
            if case == "scratch":
                other = home / "other"; other.mkdir()
                setter = "set -gx TMPDIR '%s'" if shell == "fish" else "export TMPDIR='%s'"
                tty.run(setter % other + "; printf '\\036ready\\037'", lambda data: b"\x1eready\x1f" in data)
            lock = None
            if case == "expiry-lock":
                gate = Path("/tmp/.audatty-install-control-" + str(os.getuid()))
                gate.mkdir(exist_ok=True, mode=0o700)
                lock = subprocess.Popen(["flock", str(gate / "publication"), "sleep", "4"])
                time.sleep(.2)
            try:
                result = tty.run(apply + "; printf '\\036returned\\037'", lambda data: b"\x1ereturned\x1f" in data)
            finally:
                if lock:
                    lock.wait(timeout=6)
            if case == "duplicate":
                assert (home / "Report file").is_file()
                before = (home / "Report file").stat().st_mtime_ns
                repeated = tty.run(apply + "; printf '\\036returned\\037'", lambda data: b"\x1ereturned\x1f" in data)
                assert not any(f[8] == "end" for f in frames(repeated))
                assert (home / "Report file").stat().st_mtime_ns == before
            else:
                assert not (home / "Report file").exists()
                if case != "scratch":
                    assert any(f[8:] == ["failure", "target_changed"] for f in frames(result)), frames(result)
            print("PASS", shell, "lifecycle-" + case)
        finally:
            tty.close()


def validation(generated, shell, case):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder); scratch = home / "scratch"; scratch.mkdir()
        rc = {"bash": home / ".bashrc", "zsh": home / ".zshrc", "fish": home / ".config/fish/config.fish"}[shell]
        rc.parent.mkdir(parents=True, exist_ok=True)
        if case == "invalid":
            rc.write_text("if end\n" if shell == "fish" else "if then\n")
        if case == "startup-hook":
            (home / ".bashrc").write_text("touch '%s'\n" % (home / "startup-ran"))
            (home / ".bash_profile").write_text('. "$HOME/.bashrc"\n')
        hook = home / "environment-hook"
        hook.write_text("touch '%s'\n" % (home / "hook-ran"))
        tty = Shell(home, shell, scratch)
        try:
            if case == "unavailable":
                tools = home / "tools"; tools.mkdir()
                wrapper = tools / shell; wrapper.write_text("#!/bin/sh\nexit 126\n"); wrapper.chmod(0o700)
                setter = "set -gx PATH '%s' $PATH" if shell == "fish" else "export PATH='%s':$PATH"
                tty.run(setter % tools + "; printf '\\036ready\\037'", lambda data: b"\x1eready\x1f" in data)
            setter = "set -gx BASH_ENV '%s'; set -gx ENV '%s'" if shell == "fish" else "export BASH_ENV='%s' ENV='%s'"
            tty.run(setter % (hook, hook) + "; printf '\\036ready\\037'", lambda data: b"\x1eready\x1f" in data)
            inspected = tty.run((generated / ("builtin-" + shell + "-inspect.txt")).read_text(), phase_done)
            assert not (home / "hook-ran").exists(), "Inspection executed an inherited startup hook"
            assert not (home / "startup-ran").exists(), "Inspection executed account startup during the tmux probe"
            reports = frames(inspected)
            if case == "invalid" and shell != "zsh":
                assert any(f[8] == "failure" for f in reports), reports
            else:
                assert not any(f[8] == "failure" for f in reports), reports
                manifest = b"".join(bytes.fromhex(f[10]) for f in reports if f[8] == "manifest-chunk")
                statuses = [fields["status"] for (kind, _), fields in manifest_records(manifest).items() if kind == "validation"]
                assert statuses and all(s in ("PASSED", "NOT_CHECKED") for s in statuses), statuses
                if case == "unavailable":
                    assert "NOT_CHECKED" in statuses
            print("PASS", shell, "validation-" + case)
        finally:
            tty.close()


def allocation(generated, shell):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder); scratch = home / "scratch"; scratch.mkdir()
        tty = Shell(home, shell, scratch)
        root = scratch / (".audatty-install-" + str(os.getuid()))
        original = (generated / "runner.sh").read_text()
        launch = (generated / "inspect.txt").read_text()
        token = "12345678123412341234123456789abc"
        def command(number):
            revised = original.replace(token, "%032x" % number)
            return replace_runner(launch, original, revised).replace(token, "%032x" % number) + "; printf '\\036returned\\037'"
        def run(number):
            return tty.run(command(number), lambda data: b"\x1ereturned\x1f" in data)
        try:
            assert any(f[8] == "inspection-end" for f in frames(run(1)))
            unrelated = root / "unrelated-private-data"
            unrelated.mkdir(mode=0o700)
            (unrelated / "deadline").write_text("1"); (unrelated / "live").write_text("preserve")
            assert any(f[8] == "inspection-end" for f in frames(run(2)))
            assert unrelated.is_dir() and (unrelated / "live").read_text() == "preserve", "Reclamation changed unrelated data"
            assert any(f[8] == "inspection-end" for f in frames(run(3)))
            # Simulate a killed allocation between mkdir and writing its deadline.
            incomplete = root / (("%032x" % 9) + "-1")
            incomplete.mkdir(mode=0o700)
            (incomplete / "identity").write_text("audatty-stage;2;" + incomplete.name)
            (incomplete / "identity").chmod(0o600); (incomplete / "live").touch(mode=0o600)
            os.utime(incomplete / "identity", (1, 1)); os.utime(incomplete, (1, 1))
            fourth = run(4)
            assert any(f[8] == "inspection-end" for f in frames(fourth)), "Expired incomplete stage blocked allocation"
            assert not incomplete.exists()
            assert not any(f[8] == "inspection-end" for f in frames(run(5))), "Fifth retained stage was admitted"
            first = root / (("%032x" % 1) + "-1")
            with (first / "live").open("r+") as live:
                fcntl.flock(live, fcntl.LOCK_EX | fcntl.LOCK_NB)
                (first / "deadline").write_text("1")
                assert not any(f[8] == "inspection-end" for f in frames(run(5)))
                assert first.is_dir(), "Active expired stage was reclaimed"
            assert any(f[8] == "inspection-end" for f in frames(run(5)))
            assert not first.exists()
            assert len([p for p in root.iterdir() if p.is_dir() and p != unrelated]) == 4
            print("PASS", shell, "allocation-cap-incomplete-expiry-active-preservation")
        finally:
            tty.close()


def context_change(generated, shell, case):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder); scratch = home / "scratch"; scratch.mkdir()
        tty = Shell(home, shell, scratch)
        try:
            if case == "roots":
                setter = "set -g ZDOTDIR '%s'; set -g XDG_CONFIG_HOME '%s'" if shell == "fish" else "ZDOTDIR='%s'; XDG_CONFIG_HOME='%s'"
                tty.run(setter % (home / "zroot", home / "fish-one") + "; printf '\\036ready\\037'", lambda data: b"\x1eready\x1f" in data)
            reviewed = tty.run((generated / "inspect.txt").read_text(), phase_done)
            assert any(f[8] == "inspection-end" for f in frames(reviewed))
            if case == "roots":
                setter = "set -g XDG_CONFIG_HOME '%s'" if shell == "fish" else "XDG_CONFIG_HOME='%s'"
                tty.run(setter % (home / "fish-two") + "; printf '\\036ready\\037'", lambda data: b"\x1eready\x1f" in data)
            else:
                assert shell == "bash"
                (home / ".zshrc").write_text("printf '\\036replaced\\037'\n")
                tty.run("exec zsh -i", lambda data: b"\x1ereplaced\x1f" in data)
            command = (generated / "apply.txt").read_text().replace("a" * 64, frames(reviewed)[-1][-1])
            applied = tty.run(command, phase_done)
            assert any(f[8:] == ["failure", "target_changed"] for f in frames(applied)), frames(applied)
            assert not (home / "Report file").exists()
            print("PASS", shell, "context-" + case)
        finally:
            tty.close()


def manifest_records(data):
    records = {}
    for line in data.decode().splitlines()[1:]:
        kind, identifier, field, value = line.split(";")
        records.setdefault((kind, identifier), {})[field] = bytes.fromhex(value).decode()
    return records


def migration(generated, shell, case):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder)
        scratch = home / "scratch"
        scratch.mkdir()
        source = home / {"bash": ".bashrc.d/001-audatty-base", "zsh": ".zshrc.d/001-audatty-base", "fish": ".config/fish/conf.d/001-audatty-base.fish"}[shell]
        source.parent.mkdir(parents=True)
        original = (generated / ("legacy-" + shell + ".txt")).read_text()
        source.write_text(original)
        if case == "collision":
            twin = home / ".bashrc.d/second-legacy"
            twin.parent.mkdir(parents=True, exist_ok=True); twin.write_text(original)
        tty = Shell(home, shell, scratch)
        try:
            observed = tty.run((generated / "inspect.txt").read_text(), lambda data: any(f[8] == "inspection-end" for f in frames(data)))
            manifest = b"".join(bytes.fromhex(f[10]) for f in frames(observed) if f[8] == "manifest-chunk")
            candidates = [(identifier, fields) for (kind, identifier), fields in manifest_records(manifest).items() if kind == "migration"]
            assert len(candidates) == (2 if case == "collision" else 1), candidates
            candidate, _ = candidates[0]
            move = case in ("move", "combined") or case.endswith("failure")
            rename = case in ("rename", "combined") or case.endswith("failure")
            comment = case in ("comment", "combined") or case.endswith("failure")
            script = (generated / "runner.sh").read_text()
            choice = "legacy_choose '%s' %s %s %s '%s' 'renamed.disabled'" % (candidate, str(move).lower(), str(rename).lower(), str(comment).lower(), home / ".disabled")
            if case == "collision":
                choice = "\n".join("legacy_choose '%s' true true false '%s' 'renamed.disabled'" % (identifier, home / ".disabled") for identifier, _ in candidates)
            revised = script.replace("revision=1\n", "revision=2\n", 1).replace("legacy_choices() {\n:\n}", "legacy_choices() {\n" + choice + "\n}", 1)
            assert revised != script and choice in revised
            launch = (generated / "inspect.txt").read_text().replace("revision=1;", "revision=2;", 1)
            launch = launch.replace(base64.b64encode(script.encode()).decode(), base64.b64encode(revised.encode()).decode())
            launch = launch.replace(hashlib.sha256(script.encode()).hexdigest(), hashlib.sha256(revised.encode()).hexdigest())
            reviewed = tty.run(launch, lambda data: any(f[8] in ("inspection-end", "failure") for f in frames(data)))
            if case == "collision":
                assert any(f[8:] == ["failure", "conflict"] for f in frames(reviewed)), frames(reviewed)
                assert source.read_text() == original and twin.read_text() == original
                assert not (home / ".disabled").exists() and not (home / "Report file").exists()
                print("PASS", shell, "migration-collision"); return
            assert not any(f[8] == "failure" for f in frames(reviewed)), frames(reviewed)
            digest = frames(reviewed)[-1][-1]
            apply = (generated / "apply.txt").read_text().replace("revision=1;", "revision=2;", 1).replace("a" * 64, digest)
            apply = apply.replace(hashlib.sha256(script.encode()).hexdigest(), hashlib.sha256(revised.encode()).hexdigest())
            if case.endswith("failure"):
                wrappers = home / "wrappers"; wrappers.mkdir()
                executable = "cp" if case == "backup-failure" else "mv"
                wrapper = wrappers / executable
                match = "*.audatty-snippet-backups*" if executable == "cp" else "*renamed.disabled*"
                wrapper.write_text('#!/bin/sh\ncase "$*" in ' + match + ') exit 1 ;; esac\nexec /usr/bin/' + executable + ' "$@"\n')
                wrapper.chmod(0o700)
                setter = "set -gx PATH '%s' $PATH" if shell == "fish" else "export PATH='%s':$PATH"
                tty.run(setter % wrappers + "; printf '\\036ready\\037'", lambda data: b"\x1eready\x1f" in data)
            applied = tty.run(apply, lambda data: any(f[8] in ("end", "failure") for f in frames(data)))
            if case.endswith("failure"):
                assert any(f[8:] == ["failure", "io"] for f in frames(applied)), frames(applied)
                if case == "backup-failure":
                    assert source.read_text() == original and not (home / "Report file").exists()
                else:
                    assert all(line.startswith("# ") for line in source.read_text().splitlines())
                    assert (home / "Report file").is_file() and not (home / ".disabled/renamed.disabled").exists()
                    assert any(f[8:] == ["effect-result", "comment-" + candidate, "installed"] for f in frames(applied))
                    assert any(f[8:] == ["effect-result", "file", "installed"] for f in frames(applied))
                print("PASS", shell, "migration-" + case)
                return
            assert not any(f[8] == "failure" for f in frames(applied)), frames(applied)
            complete_results(reviewed, applied)
            destination = (home / ".disabled" if move else source.parent) / ("renamed.disabled" if rename else source.name)
            assert destination.is_file(), destination
            assert source.exists() == (destination == source)
            if comment:
                assert all(line.startswith("# ") for line in destination.read_text().splitlines())
            else:
                assert destination.read_text() == original
            backups = list((home / ".audatty-snippet-backups").glob("*/*"))
            assert len(backups) == 1 and backups[0].read_text() == original
            print("PASS", shell, "migration-" + case)
        finally:
            tty.close()


def inspect(generated, shell, noexec=False, apply=False, case="normal", builtins=False):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder)
        with tempfile.TemporaryDirectory(dir="/dev/shm" if noexec else folder) as scratch:
            if noexec:
                options = subprocess.check_output(["findmnt", "-T", scratch, "-no", "OPTIONS"], text=True)
                assert "noexec" in options.split(","), "noexec fixture unavailable"
            tty = Shell(home, shell, scratch)
            try:
                prefix = "builtin-" + shell + "-" if builtins else ""
                result = tty.run((generated / (prefix + "inspect.txt")).read_text(), lambda data: any(f[8] in ("inspection-end", "failure") for f in frames(data)))
                reports = frames(result)
                assert not any(f[8] == "failure" for f in reports), reports
                assert all(f[2] == "2" and f[5] == "inspect" for f in reports)
                assert [int(f[6]) for f in reports] == list(range(1, len(reports) + 1))
                manifest = b"".join(bytes.fromhex(f[10]) for f in reports if f[8] == "manifest-chunk")
                assert hashlib.sha256(manifest).hexdigest() == reports[-1][-1]
                assert not (home / "Report file").exists(), "Inspect published a target"
                assert b"fixture caf" not in manifest, "Raw private file content in report"
                if apply:
                    stage = Path(scratch) / (".audatty-install-" + str(os.getuid())) / "12345678123412341234123456789abc-1"
                    if case == "changed":
                        (home / "Report file").write_text("external change")
                    if case == "tamper":
                        (stage / "work/1/body").write_text("changed staged bytes")
                    command = (generated / (prefix + "apply.txt")).read_text().replace("a" * 64, reports[-1][-1])
                    applied = tty.run(command, lambda data: any(f[8] in ("end", "failure") for f in frames(data)))
                    if case in ("changed", "tamper"):
                        assert any(f[8:] == ["failure", "target_changed"] for f in frames(applied)), frames(applied)
                        assert not (home / "Report file").exists() if case == "tamper" else (home / "Report file").read_text() == "external change"
                    else:
                        assert not any(f[8] == "failure" for f in frames(applied)), frames(applied)
                        complete_results(result, applied)
                        if builtins:
                            rc = {"bash": home / ".bashrc", "zsh": home / ".zshrc", "fish": home / ".config/fish/config.fish"}[shell]
                            assert rc.is_file() and "@@DIRECTORY_HOOK@@" not in rc.read_text()
                            assert "allow-passthrough" in (home / ".tmux.conf").read_text()
                            env = dict(os.environ, HOME=str(home), TERM="xterm")
                            for variable in ("BASH_ENV", "ENV", "ZDOTDIR", "XDG_CONFIG_HOME", "AUDATTY_INSTALL_PROTOCOL"):
                                env.pop(variable, None)
                            check = {"bash": ["bash", "--noprofile", "--rcfile", str(rc), "-ic", "declare -F __audatty_report_directory >/dev/null"],
                                     "zsh": ["zsh", "-ic", "typeset -f __audatty_report_directory >/dev/null"],
                                     "fish": ["fish", "--private", "--interactive", "--command", "functions -q __audatty_fish_directory"]}[shell]
                            startup = subprocess.run(check, env=env, cwd=home, capture_output=True, timeout=10)
                            assert startup.returncode == 0, startup.stderr[-1200:]
                            assert b"command not found" not in startup.stderr and b"@@DIRECTORY_HOOK@@" not in startup.stderr
                        else:
                            assert (home / "Report file").read_text() == "fixture café\n"
                print("PASS", shell, "apply-" + case if apply else "noexec" if noexec else "stage")
            finally:
                tty.close()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("generated", type=Path)
    parser.add_argument("--group", default="stage")
    parser.add_argument("--shell", choices=["bash", "zsh", "fish"], default="bash")
    parser.add_argument("--case", default="normal")
    args = parser.parse_args()
    assert shutil.which(args.shell), "Required interpreter unavailable: " + args.shell
    if args.group == "migration":
        migration(args.generated, args.shell, args.case)
    elif args.group == "custom":
        custom(args.generated, args.shell, args.case)
    elif args.group == "concurrency":
        concurrency(args.generated, args.shell)
    elif args.group == "lifecycle":
        lifecycle(args.generated, args.shell, args.case)
    elif args.group == "validation":
        validation(args.generated, args.shell, args.case)
    elif args.group == "allocation":
        allocation(args.generated, args.shell)
    elif args.group == "context":
        context_change(args.generated, args.shell, args.case)
    else:
        inspect(args.generated, args.shell, args.group in ("noexec", "presets"), args.group in ("apply", "presets"), args.case, args.group == "presets")


if __name__ == "__main__":
    main()
