"""Run inside a disposable fixture container with a synthetic sudo account."""

import base64
import os
from pathlib import Path
import pty
import re
import select
import tempfile
import time
import unittest

HELPER = Path("/fixture/sudo-askpass.py")
BODY = Path("/fixture/sudo-body.sh")
TOKEN = re.compile(rb"\x1b\]8249;audatty-sudo;1;challenge;([a-f0-9]{32})\x07")


def read_until(fd, predicate, seconds=8):
    output = bytearray()
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if not select.select([fd], [], [], max(0, deadline - time.monotonic()))[0]:
            break
        try:
            part = os.read(fd, 4096)
        except OSError:
            break
        if not part:
            break
        output.extend(part)
        if predicate(output):
            return bytes(output)
    raise AssertionError("Expected sudo helper event was not observed")


class RealSudoPtyTest(unittest.TestCase):
    def test_sudo_authenticates_with_complete_askpass_response(self):
        with tempfile.TemporaryDirectory(dir=os.environ["HOME"]) as directory:
            wrapper = Path(directory) / "wrapper.sh"
            wrapper.write_text(BODY.read_text(encoding="utf-8").replace("@@SUDO_HELPER@@", HELPER.read_text(encoding="utf-8")), encoding="utf-8")
            pid, terminal = pty.fork()
            if pid == 0:
                os.execv("/bin/sh", ["sh", str(wrapper), "-kA", "/usr/bin/true"])
            try:
                challenge = read_until(terminal, lambda value: TOKEN.search(value))
                token = TOKEN.search(challenge).group(1)
                os.write(terminal, token + b"\n")
                read_until(terminal, lambda value: b";ready;" in value)
                os.write(terminal, token + b":" + base64.b64encode(b"synthetic-fixture-value") + b"\n")
                observed = read_until(terminal, lambda value: b";finished;" in value)
                self.assertIn(b";receipt;" + token, observed)
                self.assertNotIn(b"synthetic-fixture-value", observed)
                _, status = os.waitpid(pid, 0)
                self.assertEqual(os.waitstatus_to_exitcode(status), 0)
            finally:
                os.close(terminal)

    def test_unanswered_challenge_falls_back_to_normal_sudo(self):
        with tempfile.TemporaryDirectory(dir=os.environ["HOME"]) as directory:
            wrapper = Path(directory) / "wrapper.sh"
            wrapper.write_text(BODY.read_text(encoding="utf-8").replace("@@SUDO_HELPER@@", HELPER.read_text(encoding="utf-8")), encoding="utf-8")
            pid, terminal = pty.fork()
            if pid == 0:
                os.execv("/bin/sh", ["sh", str(wrapper), "-kA", "/usr/bin/true"])
            try:
                observed = read_until(terminal, lambda value: b"password for fixture" in value.lower())
                self.assertIn(b";finished;", observed)
                os.write(terminal, b"synthetic-fixture-value\n")
                _, status = os.waitpid(pid, 0)
                self.assertEqual(os.waitstatus_to_exitcode(status), 0)
            finally:
                os.close(terminal)


if __name__ == "__main__":
    unittest.main()
