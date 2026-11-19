"""Use disposable homes, real controlling terminals and the two Java-generated launch forms."""
import argparse
import ctypes
import ctypes.util
import os
from pathlib import Path
import pty
import select
import shutil
import signal
import tempfile
import time


def check(shell, method, case, generated):
    with tempfile.TemporaryDirectory() as temp:
        home = Path(temp)
        (home / "scratch").mkdir()
        target = home / "Test dir" / "Report's file"
        content = b"literal ' caf\xc3\xa9\\$\n"
        if case == "default-acl":
            target.parent.mkdir()
            acl = ctypes.CDLL(ctypes.util.find_library("acl"), use_errno=True)
            acl.acl_from_text.restype = ctypes.c_void_p
            handle = ctypes.c_void_p(acl.acl_from_text(b"u::rwx,g::rwx,o::rwx"))
            assert handle and acl.acl_set_file(os.fsencode(target.parent), 0x4000, handle) == 0
            acl.acl_free(handle)
        if case in ("replace", "changed", "current", "link"):
            target.parent.mkdir()
            if case == "link":
                referent = home / "real"
                referent.write_bytes(b"original")
                target.symlink_to(referent)
            else:
                target.write_bytes(content if case == "current" else b"original")
                target.chmod(0o640)
        shutil.copyfile(generated / "bundle.sh", home / "bundle.sh")
        launch = "sh ./bundle.sh" if method == "file" else (generated / "launch.txt").read_text()
        pid, fd = pty.fork()
        if pid == 0:
            os.chdir(home)
            os.environ.update(HOME=temp, TMPDIR=str(home / "scratch"), TERM="xterm", HISTFILE="/dev/null")
            os.environ.pop("TMUX", None)
            os.execv(shell, [shell, "-c", launch])
        pending = b""
        status = None
        def wait_for(marker):
            nonlocal pending
            deadline = time.monotonic() + 12
            while marker not in pending:
                left = deadline - time.monotonic()
                if left <= 0 or not select.select([fd], [], [], left)[0]:
                    raise AssertionError(f"{case}: timed out before {marker!r}")
                try:
                    pending += os.read(fd, 65536)
                except OSError as exc:
                    raise AssertionError(f"{case}: ended early before {marker!r}: {pending[-350:]!r}") from exc
            pending = pending.split(marker, 1)[1]
        try:
            wait_for(b";0;ready;")
            if case == "link":
                wait_for(b";1;failure;unsafe_path")
                assert target.is_symlink() and target.read_bytes() == b"original"
            else:
                wait_for(b"press Enter to cancel: ")
                if case in ("create", "cancel", "loss"):
                    assert not target.parent.exists()
                if case == "loss":
                    os.killpg(pid, signal.SIGKILL)
                else:
                    if case == "changed":
                        target.write_bytes(b"changed")
                    os.write(fd, b"\r" if case == "cancel" else b"apply 12345678\r")
                    if case == "changed":
                        wait_for(b";1;failure;target_changed")
                        assert target.read_bytes() == b"changed"
                    elif case == "cancel":
                        wait_for(b";0;cancelled")
                        assert not target.parent.exists()
                    else:
                        wait_for(b";0;end")
                        assert target.read_bytes() == content
                        assert target.stat().st_mode & 0o777 == (0o600 if case in ("create", "default-acl") else 0o640)
            _, status = os.waitpid(pid, 0)
            if case == "loss":
                assert not target.parent.exists()
            else:
                assert os.waitstatus_to_exitcode(status) == (1 if case in ("link", "changed") else 0)
        finally:
            os.close(fd)
            if status is None:
                try:
                    os.killpg(pid, signal.SIGKILL)
                except ProcessLookupError:
                    pass
                os.waitpid(pid, 0)
    print(f"{Path(shell).name} {method} {case}: passed", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("generated", type=Path)
    parser.add_argument("shells", nargs="+")
    args = parser.parse_args()
    for binary in args.shells:
        for form in ("file", "command"):
            for scenario in ("create", "replace", "current", "cancel", "changed", "link", "loss", "default-acl"):
                check(binary, form, scenario, args.generated)
