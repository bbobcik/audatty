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

    def request(self, *, built_in=True):
        self.send(self.probe)
        self.wait_for(b";ready;")
        dispatched_at = int(time.time())
        self.send(self.dispatch)
        self.wait_for(b";started;")
        self.wait_for(b"Shell hold started at ")
        timestamp = self.wait_for(b"\r\n").decode("ascii")
        observed_at = int(time.time())
        started_at = datetime.strptime(timestamp, "%Y-%m-%d %H:%M:%S %z")
        assert started_at.utcoffset() == timedelta(hours=2), timestamp
        assert dispatched_at <= started_at.timestamp() <= observed_at, timestamp
        if built_in:
            self.wait_for(b"Shell held. Press Enter to resume. ")


@contextlib.contextmanager
def start_bash(source, action="default"):
    with tempfile.TemporaryDirectory() as directory:
        rc = pathlib.Path(directory) / "bashrc"
        rc.write_text(
            "PS1='TEST_PRIMARY> '; PS2='TEST_SECONDARY> '; TMOUT=4\n"
            + "fixture_hold() { :; }\n"
            + source.replace("@@ACTION@@", repr(action)).replace("@@HOLD_SECONDS@@", "6"),
            encoding="utf-8",
        )
        pid, fd = pty.fork()
        if pid == 0:
            os.environ["TERM"] = "xterm-256color"
            os.environ["TZ"] = "UTC-2"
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
        shell.send(b"Y" + shell.dispatch)
        shell.wait_for(b";rejected;")
        shell.send(b"\n")
        shell.wait_for(b"DRAFT:XY")


def verifies_custom_hold_keeps_its_empty_prompt_guard(source):
    with start_bash(source, "fixture_hold") as shell:
        shell.send(shell.draft + shell.probe)
        shell.wait_for(b";rejected;")
        shell.send(b"\n")
        shell.wait_for(b"DRAFT:X")
        shell.wait_for(shell.prompt)
        shell.request(built_in=False)


def verifies_continuation_and_unrelated_readline_are_refused(source):
    with start_bash(source) as shell:
        shell.send(b"if true; then\n")
        shell.wait_for(b"TEST_SECONDARY> ")
        shell.send(shell.probe + shell.dispatch)
        shell.wait_for(b";rejected;")
        shell.wait_for(b";rejected;")
        shell.send(b"\x03")
        shell.wait_for(shell.prompt)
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
    verifies_continuation_and_unrelated_readline_are_refused(template)
    print("Bash PTY verified hold timestamps, draft and cursor restoration, and unsafe-prompt refusals")
