"""Exercise Java-generated foreground commands in disposable real Unix PTYs."""
import argparse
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
        self.run("printf '\\036ready\\037'", lambda data: b"\x1eready\x1f" in data)

    def run(self, command, complete):
        pending = command.encode() + b"\r"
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


def inspect(generated, shell, noexec=False, apply=False, case="normal"):
    with tempfile.TemporaryDirectory() as folder:
        home = Path(folder)
        with tempfile.TemporaryDirectory(dir="/dev/shm" if noexec else folder) as scratch:
            if noexec:
                options = subprocess.check_output(["findmnt", "-T", scratch, "-no", "OPTIONS"], text=True)
                assert "noexec" in options.split(","), "noexec fixture unavailable"
            tty = Shell(home, shell, scratch)
            try:
                result = tty.run((generated / "inspect.txt").read_text(), lambda data: any(f[8] == "inspection-end" for f in frames(data)))
                reports = frames(result)
                assert all(f[2] == "2" and f[5] == "inspect" for f in reports)
                assert [int(f[6]) for f in reports] == list(range(1, len(reports) + 1))
                manifest = b"".join(bytes.fromhex(f[10]) for f in reports if f[8] == "manifest-chunk")
                import hashlib
                assert hashlib.sha256(manifest).hexdigest() == reports[-1][-1]
                assert not (home / "Report file").exists(), "Inspect published a target"
                assert b"fixture caf" not in manifest, "Raw private file content in report"
                if apply:
                    stage = Path(scratch) / (".audatty-install-" + str(os.getuid())) / "12345678123412341234123456789abc-1"
                    if case == "changed":
                        (home / "Report file").write_text("external change")
                    if case == "tamper":
                        (stage / "work/1/body").write_text("changed staged bytes")
                    command = (generated / "apply.txt").read_text().replace("a" * 64, reports[-1][-1])
                    applied = tty.run(command, lambda data: any(f[8] in ("end", "failure") for f in frames(data)))
                    if case in ("changed", "tamper"):
                        assert any(f[8:] == ["failure", "target_changed"] for f in frames(applied)), frames(applied)
                        assert not (home / "Report file").exists() if case == "tamper" else (home / "Report file").read_text() == "external change"
                    else:
                        assert not any(f[8] == "failure" for f in frames(applied)), frames(applied)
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
    inspect(args.generated, args.shell, args.group == "noexec", args.group == "apply", args.case)


if __name__ == "__main__":
    main()
