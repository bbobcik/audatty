"""Run with Python 3 and interactive Bash on a Unix PTY, passing timeout.bash."""

import contextlib
from datetime import datetime, timedelta
import os
import pathlib
import pty
import select
import signal
import sys
import tempfile
import time


class BashPrompt:
    probe = b"\033[983~"
    dispatch = b"\033[984~"
    prompt = b"TEST_PRIMARY> "
    draft = b"printf 'DRAFT:%s\\n' X"

    def __init__(self, fd):
        self.fd = fd
        self.buffer = b""

    def send(self, value):
        os.write(self.fd, value)

    def wait_for(self, marker, seconds=2):
        deadline = time.monotonic() + seconds
        while marker not in self.buffer:
            if not select.select([self.fd], [], [], max(0, deadline - time.monotonic()))[0]:
                raise AssertionError(f"Awaited {marker!r}, received {self.buffer!r}")
            self.buffer += os.read(self.fd, 8192)
        before, self.buffer = self.buffer.split(marker, 1)
        return before

    def arguments(self, seconds, action):
        payload = f"{seconds}:{action}".encode("ascii").hex()
        return b"".join(f"\033[{9900 + int(digit, 16)}~".encode("ascii") for digit in payload)

    def request(self, seconds=6, action="default"):
        self.send(self.probe)
        self.wait_for(b";ready;")
        dispatched_at = int(time.time())
        self.send(self.arguments(seconds, action) + self.dispatch)
        self.wait_for(b";started;")
        self.wait_for(f";{seconds}\a".encode("ascii"))
        self.wait_for(b"Shell hold started at ")
        timestamp = self.wait_for(b"\r\n").decode("ascii")
        observed_at = int(time.time())
        started_at = datetime.strptime(timestamp, "%Y-%m-%d %H:%M:%S %z")
        assert started_at.utcoffset() == timedelta(hours=2), timestamp
        assert dispatched_at <= started_at.timestamp() <= observed_at, timestamp
        if action == "default":
            self.wait_for(b"Shell held. Press Enter to resume. ")
        else:
            self.wait_for(f"CUSTOM HOLD {seconds}\r\n".encode("ascii"))


@contextlib.contextmanager
def start_bash(source):
    with tempfile.TemporaryDirectory() as directory:
        rc = pathlib.Path(directory) / "bashrc"
        rc.write_text(
            "PS1='TEST_PRIMARY> '; PS2='TEST_SECONDARY> '; TMOUT=4\n"
            + "fixture_hold() { printf 'CUSTOM HOLD %s\\n' \"$1\"; }\n"
            + source,
            encoding="utf-8",
        )
        pid, fd = pty.fork()
        if pid == 0:
            os.environ["TERM"] = "xterm-256color"
            os.environ["TZ"] = "UTC-2"
            os.environ["HOME"] = directory
            os.environ["INPUTRC"] = "/dev/null"
            os.environ.pop("TMUX", None)
            os.environ.pop("TMUX_PANE", None)
            os.execvp("bash", ["bash", "--noprofile", "--rcfile", str(rc), "-i"])
        try:
            shell = BashPrompt(fd)
            shell.wait_for(shell.prompt)
            yield shell
        finally:
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
            os.waitpid(pid, 0)
            os.close(fd)


def verifies_draft_after_hold(source, press_enter):
    with start_bash(source) as shell:
        shell.send(shell.draft + b"\033[D")
        shell.request()
        if press_enter:
            time.sleep(4.2)
            shell.send(b"\n")
        candidate = shell.wait_for(shell.prompt + shell.draft, 8)
        assert b"DRAFT:X" not in candidate
        shell.send(b"Y\n")
        shell.wait_for(b"DRAFT:YX")


def verifies_concurrent_edits_are_untouched(source):
    with start_bash(source) as shell:
        shell.send(shell.draft + shell.probe)
        shell.wait_for(b";ready;")
        shell.send(b"Y" + shell.arguments(6, "default") + shell.dispatch)
        shell.wait_for(b";rejected;")
        shell.send(b"\n")
        shell.wait_for(b"DRAFT:XY")


def verifies_custom_hold_keeps_its_empty_prompt_guard(source):
    with start_bash(source) as shell:
        shell.send(shell.draft + shell.probe)
        shell.wait_for(b";ready;")
        shell.send(shell.arguments(6, "fixture_hold") + shell.dispatch)
        shell.wait_for(b";rejected;")
        shell.send(b"\n")
        shell.wait_for(b"DRAFT:X")
        shell.wait_for(shell.prompt)
        shell.request(9223372036854775807, "fixture_hold")


def verifies_large_builtin_hold_and_argument_validation(source):
    with start_bash(source) as shell:
        shell.request(999999999)
        shell.send(b"\n")
        shell.wait_for(shell.prompt)
        for seconds, action in ((9223372036854775808, "default"), (0, "default"), (6, "missing"), (6, "exit")):
            shell.send(shell.probe)
            shell.wait_for(b";ready;")
            shell.send(shell.arguments(seconds, action) + shell.dispatch)
            shell.wait_for(b";rejected;")
        shell.request(2)
        shell.wait_for(shell.prompt, 4)


def verifies_continuation_and_unrelated_readline_are_refused(source):
    with start_bash(source) as shell:
        shell.send(b"if true; then\n")
        shell.wait_for(b"TEST_SECONDARY> ")
        shell.send(shell.probe + shell.dispatch)
        shell.wait_for(b";rejected;")
        shell.wait_for(b";rejected;")
    with start_bash(source) as shell:
        shell.send(b"read -e -p 'TEST_READ> ' reply\n")
        shell.wait_for(b"TEST_READ> ")
        shell.send(shell.probe + shell.dispatch)
        shell.wait_for(b";rejected;")
        shell.wait_for(b";rejected;")


if __name__ == "__main__":
    template = pathlib.Path(sys.argv[1]).read_text(encoding="utf-8")
    verifies_draft_after_hold(template, True)
    verifies_draft_after_hold(template, False)
    verifies_concurrent_edits_are_untouched(template)
    verifies_custom_hold_keeps_its_empty_prompt_guard(template)
    verifies_large_builtin_hold_and_argument_validation(template)
    verifies_continuation_and_unrelated_readline_are_refused(template)
    print("Bash PTY verified parameterized holds, large durations, draft restoration, and unsafe-prompt refusals")
