"""Exercise an OS account transition, optionally through tmux, solely in disposable local homes."""
import os
from pathlib import Path
import pty
import pwd
import select
import shutil
import signal
import sys
import tempfile
import time

source = Path(sys.argv[1]).resolve()
user = pwd.getpwnam("nobody")
assert os.getuid() == 0 and user.pw_uid != 0
for multiplexed in (False, True):
    with tempfile.TemporaryDirectory() as temp:
        home = Path(temp)
        os.chown(home, user.pw_uid, user.pw_gid)
        scratch = home / "scratch"
        scratch.mkdir()
        os.chown(scratch, user.pw_uid, user.pw_gid)
        bundle = home / "bundle.sh"
        shutil.copyfile(source, bundle)
        config = home / "tmux.conf"
        config.write_text("set -g allow-passthrough on\nset -g status off\n")
        pid, fd = pty.fork()
        if pid == 0:
            os.chdir(home)
            argv = ["runuser", "--pty", "-u", user.pw_name, "--", "env", "HOME=" + temp, "TMPDIR=" + str(scratch), "TERM=xterm"]
            if multiplexed:
                argv += ["tmux", "-S", str(home / "tmux"), "-f", str(config), "new", "-s", "fixture"]
            os.execvp("runuser", argv + ["sh", str(bundle)])
        pending = b""
        def wait(marker):
            global pending
            deadline = time.monotonic() + 12
            while marker not in pending:
                left = deadline - time.monotonic()
                if left <= 0 or not select.select([fd], [], [], left)[0]:
                    raise AssertionError(f"Missing {marker!r} (tmux={multiplexed})")
                pending += os.read(fd, 65536)
            pending = pending.split(marker, 1)[1]
        done = False
        try:
            wait(b";0;ready;" + user.pw_name.encode().hex().encode() + b";")
            wait(b";0;inspected")
            os.write(fd, b"apply 12345678\r")
            wait(b";0;end")
            _, status = os.waitpid(pid, 0)
            done = True
            assert os.waitstatus_to_exitcode(status) == 0
            result = home / "Test dir" / "Report's file"
            assert result.stat().st_uid == user.pw_uid
            print(f"origin_uid=0 effective_uid={user.pw_uid} published_owner={result.stat().st_uid} tmux={multiplexed}", flush=True)
        finally:
            if not done:
                os.kill(pid, signal.SIGKILL)
                os.waitpid(pid, 0)
            os.close(fd)
