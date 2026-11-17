"""One-session sudo askpass relay over the existing no-PTY SSH channel."""

import base64
import os
from pathlib import Path
import select
import shutil
import socket
import stat
import sys
import time
import uuid

ASKPASS = """#!/usr/bin/env python3
import os
import socket
from pathlib import Path
import sys
os.chdir(Path(__file__).resolve().parent)
with socket.socket(socket.AF_UNIX) as channel:
    channel.settimeout(65)
    channel.connect('request.sock')
    with channel.makefile('rb') as reply:
        value = reply.readline(1026)
        if not value or not value.endswith(b'\\n') or len(value) > 1025:
            sys.exit(1)
        sys.stdout.buffer.write(value)
"""

def event(message):
    print(message, flush=True)


def broker(server):
    waiting = None
    request = 0
    deadline = 0
    try:
        event("READY")
        while True:
            readers = [sys.stdin.buffer, server]
            timeout = None
            if waiting is not None:
                readers.append(waiting)
                timeout = max(0, deadline - time.monotonic())
            ready, _, _ = select.select(readers, [], [], timeout)
            if waiting is not None and (time.monotonic() >= deadline or waiting in ready):
                waiting.close()
                waiting = None
                event(f"CANCEL {request}")
            if sys.stdin.buffer in ready:
                line = sys.stdin.buffer.readline(1450)
                if not line or not line.endswith(b"\n"):
                    break
                parts = line.rstrip(b"\n").split(b" ", 2)
                if waiting is not None and len(parts) >= 2 and parts[1] == str(request).encode("ascii"):
                    if len(parts) == 3 and parts[0] == b"VALUE":
                        value = base64.b64decode(parts[2], validate=True)
                        if (time.monotonic() < deadline and 0 < len(value) <= 1024
                                and b"\n" not in value and b"\r" not in value and b"\0" not in value):
                            waiting.sendall(value + b"\n")
                    waiting.close()
                    waiting = None
            if server in ready:
                client, _ = server.accept()
                client.settimeout(1)
                if waiting is not None:
                    client.close()
                    continue
                waiting = client
                request += 1
                deadline = time.monotonic() + 60
                event(f"ASK {request}")
    finally:
        if waiting is not None:
            waiting.close()


def main():
    identity = str(uuid.UUID(sys.argv[1]))
    os.umask(0o077)
    home = Path.home().resolve(strict=True)
    verify_directory(home, 0o022)
    parent = home / ".audatty-sudo"
    parent.mkdir(mode=0o700, exist_ok=True)
    verify_directory(parent, 0o077)
    base = parent / identity
    base.mkdir(mode=0o700)
    try:
        helper = base / "askpass"
        helper.write_text(ASKPASS, encoding="utf-8")
        helper.chmod(0o700)
        with socket.socket(socket.AF_UNIX) as server:
            os.chdir(base)
            server.bind("request.sock")
            server.listen(2)
            broker(server)
    finally:
        os.chdir(parent)
        shutil.rmtree(base)


def verify_directory(path, forbidden_mode):
    info = path.lstat()
    if not stat.S_ISDIR(info.st_mode) or info.st_uid != os.getuid() or info.st_mode & forbidden_mode:
        raise OSError("Unsafe sudo companion directory")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, IndexError):
        sys.exit(1)
