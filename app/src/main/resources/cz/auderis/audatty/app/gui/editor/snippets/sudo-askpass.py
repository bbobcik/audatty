#!/usr/bin/env python3
"""A one-request terminal askpass helper."""

import base64
import binascii
import os
from pathlib import Path
import secrets
import select
import signal
import socket
import sys
import time

capability_confirmed = False


def decode_response(token, payload):
    if len(payload) > 1500 or not payload.endswith(b"\n"):
        return None
    prefix = token.encode("ascii") + b":"
    if not payload.startswith(prefix):
        return None
    try:
        value = base64.b64decode(payload[len(prefix):-1], validate=True)
    except (ValueError, binascii.Error):
        return None
    if not value or len(value) > 1024 or any(character in value for character in (b"\0", b"\r", b"\n")):
        return None
    return value


def read_line(fd, seconds, limit):
    deadline = time.monotonic() + seconds
    result = bytearray()
    while len(result) < limit:
        remaining = deadline - time.monotonic()
        if remaining <= 0 or not select.select([fd], [], [], remaining)[0]:
            return None
        byte = os.read(fd, 1)
        if not byte:
            return None
        result.extend(byte)
        if byte == b"\n":
            return bytes(result)
    return None


def send_signal(fd, event, token, *fields):
    payload = ";".join(("audatty-sudo", "1", event, token, *fields))
    os.write(fd, b"\033]8249;" + payload.encode("ascii") + b"\007")


def text_field(value):
    encoded = "".join(character if character.isprintable() else " " for character in value).encode("utf-8")
    return encoded[:512].decode("utf-8", errors="ignore").encode("utf-8").hex()


def command_line():
    try:
        raw = Path("/proc", str(os.getppid()), "cmdline").read_bytes()[:4096]
        return raw.replace(b"\0", b" ").decode("utf-8", errors="replace").strip()
    except OSError:
        return ""


def main():
    import pwd
    import termios
    import tty

    global capability_confirmed

    def interrupted(_signum, _frame):
        raise InterruptedError()

    signal.signal(signal.SIGHUP, interrupted)
    signal.signal(signal.SIGTERM, interrupted)
    token = secrets.token_hex(16)
    fd = os.open("/dev/tty", os.O_RDWR)
    saved = termios.tcgetattr(fd)
    secret = None
    try:
        tty.setcbreak(fd, termios.TCSANOW)
        send_signal(fd, "challenge", token)
        reply = read_line(fd, 0.3, 128)
        if reply != token.encode("ascii") + b"\n":
            (Path(__file__).resolve().parent / "unavailable").touch(mode=0o600)
            return 1
        capability_confirmed = True
        send_signal(fd, "ready", token, text_field(pwd.getpwuid(os.getuid()).pw_name),
                    text_field(socket.gethostname()), text_field(command_line()))
        reply = read_line(fd, 60, 1500)
        secret = decode_response(token, reply) if reply else None
        if secret is None:
            return 1
        send_signal(fd, "receipt", token)
    finally:
        try:
            send_signal(fd, "finished", token)
        finally:
            termios.tcsetattr(fd, termios.TCSANOW, saved)
            os.close(fd)
    sys.stdout.buffer.write(secret + b"\n")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, KeyboardInterrupt):
        if not capability_confirmed:
            try:
                (Path(__file__).resolve().parent / "unavailable").touch(mode=0o600)
            except OSError:
                pass
        sys.exit(1)
