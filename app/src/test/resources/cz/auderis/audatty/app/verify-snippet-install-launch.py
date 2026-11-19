"""Paste a full prepared command at real interactive prompts, then cancel from the coordinator."""
import os
import pathlib
import pty
import select
import signal
import sys
import tempfile
import threading
import time

command = pathlib.Path(sys.argv[1]).read_bytes()
assert command and b"\r" not in command and b"\n" not in command
for shell in sys.argv[2:]:
    with tempfile.TemporaryDirectory() as name:
        home = pathlib.Path(name)
        kind = pathlib.Path(shell).name
        if kind == "bash":
            (home / ".bashrc").write_text("unset HISTFILE; PS1='INSTALL-FIXTURE> '\n")
            args = [shell, "--noprofile", "-i"]
        elif kind == "zsh":
            module_dir = os.environ.get("AUDATTY_FIXTURE_ZSH_MODULES")
            (home / ".zshenv").write_text(f"module_path=('{module_dir}' $module_path)\n" if module_dir else "")
            (home / ".zshrc").write_text("unset HISTFILE; PS1='INSTALL-FIXTURE> '\n")
            args = [shell, "-i"]
        else:
            init = "function fish_prompt; printf 'INSTALL-FIXTURE> '; end"
            data = os.environ.get("AUDATTY_FIXTURE_FISH_DATA")
            if data:
                init = "set -g __fish_data_dir '" + data + "'; set -g fish_function_path '" + data + "/functions'; source '" + data + "/config.fish'; " + init
            args = [shell, "--interactive", "-C", init]
        pid, fd = pty.fork()
        if pid == 0:
            os.chdir(home)
            os.environ.update(HOME=name, TMPDIR=name, TERM="xterm-256color", INPUTRC="/dev/null")
            os.environ.pop("TMUX", None)
            os.execv(shell, args)
        pending = b""
        def wait(marker, seconds=20):
            global pending
            deadline = time.monotonic() + seconds
            while marker not in pending:
                delay = deadline - time.monotonic()
                if delay <= 0 or not select.select([fd], [], [], delay)[0]:
                    import re
                    errors = [re.sub(rb"[A-Za-z0-9+/=]{40,}", b"[data]", line)[:160]
                              for line in pending.splitlines() if line.startswith(b"fish:") or line.startswith(b"base64:")]
                    diagnostics = [x for x in (b"Unknown command", b"Incomplete launch", b"not found", b"bracketed", b"fish:",
                                                b"INSTALL-FIXTURE>", b"command substitution") if x in pending]
                    raise AssertionError(f"{kind}: expected {marker!r}; output size {len(pending)}, markers {diagnostics}, errors {errors[-3:]}")
                pending += os.read(fd, 65536)
            pending = pending.split(marker, 1)[1]
        try:
            wait(b"INSTALL-FIXTURE> ")
            def enter():
                data = memoryview(b"\x1b[200~" + command + b"\x1b[201~\r")
                while data:
                    data = data[os.write(fd, data[:4096]):]
            sender = threading.Thread(target=enter, daemon=True)
            sender.start()
            wait(b";0;ready;")
            wait(b"press Enter to cancel: ")
            os.write(fd, b"\r")
            wait(b"Cancelled.")
            wait(b"INSTALL-FIXTURE> ")
            assert not (home / "Test dir").exists()
            sender.join(1)
            print(f"{kind}: {len(command)}-byte interactive paste, terminal cancellation, original prompt restored", flush=True)
        finally:
            os.close(fd)
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
            os.waitpid(pid, 0)
