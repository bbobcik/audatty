"""Exercise the bundled helper against a real pseudo-terminal with synthetic data."""

import base64
import os
from pathlib import Path
import pty
import re
import select
import shutil
import sys
import tempfile
import time
import unittest

HELPER = Path(__file__).parents[6] / "main/resources/cz/auderis/audatty/app/gui/editor/snippets/sudo-askpass.py"
BODY = HELPER.with_name("sudo-body.sh")
TOKEN = re.compile(rb"\x1b\]8249;audatty-sudo;1;challenge;([a-f0-9]{32})\x07")


def read_until(fd, needle, seconds=4):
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
        if needle(output):
            return bytes(output)
    raise AssertionError("Expected helper event was not observed")


class HelperPtyTest(unittest.TestCase):
    def start_helper(self, directory):
        helper = Path(directory) / "askpass.py"
        shutil.copyfile(HELPER, helper)
        out_read, out_write = os.pipe()
        pid, terminal = pty.fork()
        if pid == 0:
            os.close(out_read)
            os.dup2(out_write, 1)
            os.close(out_write)
            os.execv(sys.executable, [sys.executable, str(helper)])
        os.close(out_write)
        return pid, terminal, out_read

    def test_matching_challenge_delivers_and_acknowledges_complete_value(self):
        with tempfile.TemporaryDirectory() as directory:
            pid, terminal, output = self.start_helper(directory)
            try:
                challenge = read_until(terminal, lambda value: TOKEN.search(value))
                token = TOKEN.search(challenge).group(1)
                os.write(terminal, token + b"\n")
                read_until(terminal, lambda value: b";ready;" in value)
                os.write(terminal, token + b":" + base64.b64encode(b"synthetic") + b"\n")
                observed = read_until(terminal, lambda value: b";finished;" in value)
                self.assertIn(b";receipt;" + token, observed)
                self.assertNotIn(b"synthetic", observed)
                self.assertEqual(os.read(output, 100), b"synthetic\n")
                _, status = os.waitpid(pid, 0)
                self.assertEqual(os.waitstatus_to_exitcode(status), 0)
            finally:
                os.close(terminal)
                os.close(output)

    def test_wrapper_falls_back_to_terminal_sudo_after_unsupported_challenge(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            binary = root / "bin"
            binary.mkdir()
            sudo = binary / "sudo"
            sudo.write_text("#!/bin/sh\numask >> \"$UMASKS\"\nprintf '%s\\n' \"$*\" >> \"$INVOCATIONS\"\n"
                            "if [ \"$1\" = -A ]; then \"$SUDO_ASKPASS\"; exit $?; fi\nexit 0\n", encoding="utf-8")
            sudo.chmod(0o700)
            wrapper = root / "wrapper.sh"
            wrapper.write_text(BODY.read_text(encoding="utf-8").replace("@@SUDO_HELPER@@", HELPER.read_text(encoding="utf-8")), encoding="utf-8")
            pid, terminal = pty.fork()
            if pid == 0:
                os.environ["HOME"] = directory
                os.environ["INVOCATIONS"] = str(root / "invocations")
                os.environ["UMASKS"] = str(root / "umasks")
                os.environ["PATH"] = str(binary) + os.pathsep + os.environ["PATH"]
                os.umask(0o022)
                os.execv("/bin/sh", ["sh", str(wrapper), "-iA"])
            try:
                observed = read_until(terminal, lambda value: b";finished;" in value)
                self.assertIn(b";challenge;", observed)
                _, status = os.waitpid(pid, 0)
                self.assertEqual(os.waitstatus_to_exitcode(status), 0)
                self.assertEqual((root / "invocations").read_text(encoding="utf-8").splitlines(), ["-A -iA", "-i"])
                self.assertEqual((root / "umasks").read_text(encoding="utf-8").splitlines(), ["0022", "0022"])
            finally:
                os.close(terminal)

    def test_wrapper_forwards_the_approved_value_to_sudo(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            binary = root / "bin"
            binary.mkdir()
            sudo = binary / "sudo"
            sudo.write_text("#!/bin/sh\nvalue=$(\"$SUDO_ASKPASS\") || exit 1\n"
                            "[ \"$value\" = synthetic ]\n", encoding="utf-8")
            sudo.chmod(0o700)
            wrapper = root / "wrapper.sh"
            wrapper.write_text(BODY.read_text(encoding="utf-8").replace("@@SUDO_HELPER@@", HELPER.read_text(encoding="utf-8")), encoding="utf-8")
            pid, terminal = pty.fork()
            if pid == 0:
                os.environ["HOME"] = directory
                os.environ["PATH"] = str(binary) + os.pathsep + os.environ["PATH"]
                os.execv("/bin/sh", ["sh", str(wrapper), "-iA"])
            try:
                challenge = read_until(terminal, lambda value: TOKEN.search(value))
                token = TOKEN.search(challenge).group(1)
                os.write(terminal, token + b"\n")
                read_until(terminal, lambda value: b";ready;" in value)
                os.write(terminal, token + b":" + base64.b64encode(b"synthetic") + b"\n")
                observed = read_until(terminal, lambda value: b";finished;" in value)
                self.assertIn(b";receipt;" + token, observed)
                self.assertNotIn(b"synthetic", observed)
                _, status = os.waitpid(pid, 0)
                self.assertEqual(os.waitstatus_to_exitcode(status), 0)
            finally:
                os.close(terminal)

    def test_missing_challenge_response_reports_unavailable_and_finishes(self):
        with tempfile.TemporaryDirectory() as directory:
            pid, terminal, output = self.start_helper(directory)
            try:
                observed = read_until(terminal, lambda value: b";finished;" in value)
                self.assertIn(b";challenge;", observed)
                self.assertTrue((Path(directory) / "unavailable").is_file())
                self.assertEqual(os.read(output, 100), b"")
                _, status = os.waitpid(pid, 0)
                self.assertNotEqual(os.waitstatus_to_exitcode(status), 0)
            finally:
                os.close(terminal)
                os.close(output)


if __name__ == "__main__":
    unittest.main()
