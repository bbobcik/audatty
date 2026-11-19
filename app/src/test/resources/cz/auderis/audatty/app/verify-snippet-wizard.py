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
        source = home / ".bashrc.d/001-audatty-base"
        source.parent.mkdir()
        original = (generated / "legacy-bash.txt").read_text()
        source.write_text(original)
        tty = Shell(home, shell, scratch)
        try:
            observed = tty.run((generated / "inspect.txt").read_text(), lambda data: any(f[8] == "inspection-end" for f in frames(data)))
            manifest = b"".join(bytes.fromhex(f[10]) for f in frames(observed) if f[8] == "manifest-chunk")
            candidates = [(identifier, fields) for (kind, identifier), fields in manifest_records(manifest).items() if kind == "migration"]
            assert len(candidates) == 1, candidates
            candidate, _ = candidates[0]
            move = case in ("move", "combined")
            rename = case in ("rename", "combined")
            comment = case in ("comment", "combined")
            script = (generated / "runner.sh").read_text()
            choice = "legacy_choose '%s' %s %s %s '%s' 'renamed.disabled'" % (candidate, str(move).lower(), str(rename).lower(), str(comment).lower(), home / ".disabled")
            revised = script.replace("revision=1\n", "revision=2\n", 1).replace("legacy_choices() {\n:\n}", "legacy_choices() {\n" + choice + "\n}", 1)
            assert revised != script and choice in revised
            launch = (generated / "inspect.txt").read_text().replace("revision=1;", "revision=2;", 1)
            launch = launch.replace(base64.b64encode(script.encode()).decode(), base64.b64encode(revised.encode()).decode())
            launch = launch.replace(hashlib.sha256(script.encode()).hexdigest(), hashlib.sha256(revised.encode()).hexdigest())
            reviewed = tty.run(launch, lambda data: any(f[8] in ("inspection-end", "failure") for f in frames(data)))
            assert not any(f[8] == "failure" for f in frames(reviewed)), frames(reviewed)
            digest = frames(reviewed)[-1][-1]
            apply = (generated / "apply.txt").read_text().replace("revision=1;", "revision=2;", 1).replace("a" * 64, digest)
            apply = apply.replace(hashlib.sha256(script.encode()).hexdigest(), hashlib.sha256(revised.encode()).hexdigest())
            applied = tty.run(apply, lambda data: any(f[8] in ("end", "failure") for f in frames(data)))
            assert not any(f[8] == "failure" for f in frames(applied)), frames(applied)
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
    else:
        inspect(args.generated, args.shell, args.group in ("noexec", "presets"), args.group in ("apply", "presets"), args.case, args.group == "presets")


if __name__ == "__main__":
    main()
