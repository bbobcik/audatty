#!/usr/bin/env python3
"""AudaTTY per-account tmux timeout companion."""

import hashlib
import fcntl
import json
import os
from pathlib import Path
import re
import secrets
import stat
import subprocess
import sys
import time


STATE = Path.home() / ".audatty-tmux-timeout"
PANE = re.compile(r"%[0-9]{1,10}")
SESSION = re.compile(r"\$[0-9]+")
PROMPT = re.compile(r"([a-zA-Z0-9_-]{1,64}):([0-9]{1,10}):(-|[0-9]{1,10}):"
                    r"([0-9]{1,5}|v2):([a-zA-Z_][a-zA-Z0-9_]{0,63}):([0-9]{10,12})")
DURATION = re.compile(r"[1-9][0-9]{0,18}")
ACTION = re.compile(r"[a-zA-Z_][a-zA-Z0-9_]{0,63}")
LEASE_NAME = re.compile(r"[0-9a-f]{32}\.lease")
GENERATION = re.compile(r"[0-9a-f]{32}")
PROBE = "1b 5b 39 38 33 7e"
DISPATCH = "1b 5b 39 38 34 7e"


class Declined(Exception):
    pass


def tmux(socket, *args, limit=1):
    command = ["tmux"]
    if socket:
        command += ["-S", socket]
    reply = subprocess.run(command + list(args), text=True, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                           timeout=limit, check=False)
    if reply.returncode:
        raise Declined("unavailable")
    return reply.stdout.strip()


def data(path):
    try:
        with path.open(encoding="utf-8") as source:
            return json.loads(source.read(4096))
    except FileNotFoundError:
        raise Declined("unavailable") from None


def store(path, value):
    temporary = path.with_suffix("." + secrets.token_hex(8))
    try:
        with temporary.open("x", encoding="utf-8") as target:
            json.dump(value, target)
        temporary.replace(path)
    finally:
        temporary.unlink(missing_ok=True)


def connection_key():
    info = os.environ.get("SSH_CONNECTION", "")
    if len(info.split()) != 4 or len(info) > 256:
        raise Declined("unavailable")
    return hashlib.sha256(info.encode()).hexdigest()[:32]


def owner_path():
    return STATE / (connection_key() + ".owner")


def attach(target):
    if not os.isatty(0) or os.environ.get("TMUX") or not target or target.startswith("-"):
        raise Declined("unavailable")
    socket, server, session = tmux(None, "display-message", "-p", "-t", target,
                                  "#{socket_path}\t#{pid}\t#{session_id}").split("\t")
    if not SESSION.fullmatch(session) or not server.isdecimal() or not socket.startswith("/"):
        raise Declined("unavailable")
    owner = {"socket": socket, "server": server, "pid": os.getpid(), "tty": os.ttyname(0)}
    with guard():
        for path, lease in leases():
            if lease["owner"]["socket"] == socket and lease["owner"]["server"] == server and lease["session"] == session:
                path.unlink(missing_ok=True)
        for path in STATE.glob("*.owner"):
            if path.stat().st_mtime < time.time() - 86400:
                path.unlink(missing_ok=True)
        store(owner_path(), owner)
    os.execvp("tmux", ["tmux", "-S", socket, "attach-session", "-t", session])


def clients(owner):
    return tmux(owner["socket"], "list-clients", "-F",
                "#{client_pid}\t#{client_tty}\t#{session_id}\t#{pane_id}").splitlines()


def attached(owner):
    for row in clients(owner):
        pid, tty, session, pane = row.split("\t")
        if pid == str(owner["pid"]) and tty == owner["tty"] and SESSION.fullmatch(session) and PANE.fullmatch(pane):
            return session, pane
    raise Declined("unavailable")


def pane_state(owner, pane):
    if not PANE.fullmatch(pane):
        raise Declined("unavailable")
    fields = tmux(owner["socket"], "display-message", "-p", "-t", pane,
                  "#{pid}\t#{pane_id}\t#{pane_dead}\t#{pane_current_command}\t#{@audatty_timeout_prompt}").split("\t")
    if len(fields) != 5 or fields[:4] != [owner["server"], pane, "0", "bash"]:
        raise Declined("prompt_changed")
    value = fields[4]
    match = PROMPT.fullmatch(value)
    if match is None:
        raise Declined("prompt_changed")
    return value, match.groups()


def conditional_keys(owner, pane, value, request, sequence, detached):
    socket = owner["socket"]
    # Run client/prompt checks in the tmux server's queue immediately before targeting the pane.
    if detached:
        available = "#{==:#{L:#{?client_session,1,}},}"
    else:
        active = owner.get("active")
        format_fields = "#{client_pid}:#{session_id}" + (":#{pane_id}" if active else "")
        expected = str(owner["pid"]) + ":" + owner["session"] + (":" + active if active else "")
        available = "#{==:#{L:#{?client_session,%s:,}},%s:}" % (format_fields, expected)
    same_prompt = "#{==:#{@audatty_timeout_prompt},%s}" % value
    allowed = "#{&&:%s,#{&&:%s,#{==:#{pane_current_command},bash}}}" % (available, same_prompt)
    if sequence == PROBE:
        yes = "set-option -p -t %s @audatty_timeout_request %s ; send-keys -H -t %s %s" % (pane, request, pane, sequence)
    else:
        unchanged = "#{==:#{@audatty_timeout_request},%s}" % request
        allowed = "#{&&:%s,%s}" % (allowed, unchanged)
        yes = "send-keys -H -t %s %s" % (pane, sequence)
    reply = tmux(socket, "if-shell", "-F", "-t", pane, allowed, yes, "display-message -p declined", limit=0.15)
    return reply != "declined"


def lease_current(lease, token):
    if lease is None:
        return True
    try:
        observed = data(lease)
        return observed["token"] == token and time.time() < observed["deadline"]
    except Declined:
        return False


def handshake(owner, pane, value, detached, lease=None, token=None, parameters=None):
    _, fields = pane_state(owner, pane)
    duration, action = parameters or fields[3:5]
    check_policy(fields, duration, action)
    nonce = secrets.token_hex(12)
    limit = int((time.time() + 1.4) * 1_000_000)
    request = request_marker(owner, fields, nonce, "detached", limit, duration, action)
    mark = lambda word: nonce + ":" + word
    with guard():
        if not lease_current(lease, token):
            return "cancelled"
        if not conditional_keys(owner, pane, value, request, PROBE, detached):
            return "client_present"
    deadline = time.monotonic() + 0.65
    while time.monotonic() < deadline:
        status = tmux(owner["socket"], "show-options", "-pqv", "-t", pane, "@audatty_timeout_response")
        if status == mark("ready"):
            with guard():
                if not lease_current(lease, token):
                    return "cancelled"
                if not conditional_keys(owner, pane, value, request, DISPATCH, detached):
                    return "client_present"
            break
        if status == mark("rejected"):
            return "rejected"
        time.sleep(0.03)
    else:
        return "rejected"
    deadline = time.monotonic() + 0.65
    while time.monotonic() < deadline:
        status = tmux(owner["socket"], "show-options", "-pqv", "-t", pane, "@audatty_timeout_response")
        if status == mark("started"):
            return "started"
        if status == mark("rejected"):
            return "rejected"
        time.sleep(0.03)
    return "unavailable"


def request_marker(owner, fields, nonce, mode, expires, duration, action):
    marker = [fields[0], fields[1], nonce, mode, str(owner["pid"]), str(expires)]
    if fields[3] == "v2":
        marker.extend((duration, action))
    return ":".join(marker)


def ready_path():
    return STATE / (connection_key() + ".ready")


def prepare(owner, pane, value, fields, duration, action):
    nonce = secrets.token_hex(12)
    expires = time.time() + 0.5
    request = request_marker(owner, fields, nonce, "client", int(expires * 1_000_000), duration, action)
    if not conditional_keys(owner, pane, value, request, PROBE, False):
        return "client_present"
    while time.time() < expires:
        status = tmux(owner["socket"], "show-options", "-pqv", "-t", pane, "@audatty_timeout_response")
        if status == nonce + ":ready":
            with guard():
                store(ready_path(), {"nonce": nonce, "owner": owner, "pane": pane, "value": value,
                                     "request": request, "expires": expires})
            return "ready " + nonce
        if status == nonce + ":rejected":
            return "rejected"
        time.sleep(0.02)
    return "rejected"


def commit(nonce):
    path = ready_path()
    with guard():
        ready = data(path)
        if ready["nonce"] != nonce:
            return "prompt_changed"
        path.unlink(missing_ok=True)
        if time.time() >= ready["expires"]:
            return "expired"
        owner = ready["owner"]
        if not conditional_keys(owner, ready["pane"], ready["value"], ready["request"], DISPATCH, False):
            return "client_present"
    deadline = time.monotonic() + 0.5
    while time.monotonic() < deadline:
        status = tmux(owner["socket"], "show-options", "-pqv", "-t", ready["pane"], "@audatty_timeout_response")
        if status == nonce + ":started":
            return "started"
        if status == nonce + ":rejected":
            return "rejected"
        time.sleep(0.02)
    return "unavailable"


def lease_path(owner, pane, value):
    digest = hashlib.sha256((connection_key() + owner["server"] + pane + value).encode()).hexdigest()[:32]
    return STATE / (digest + ".lease")


def check_policy(fields, duration, action):
    if not DURATION.fullmatch(duration) or int(duration) > 9_223_372_036_854_775_807 or not ACTION.fullmatch(action):
        raise Declined("unavailable")
    if fields[3] == "v2":
        if fields[4] != "hold":
            raise Declined("prompt_changed")
    elif fields[3:5] != (duration, action):
        raise Declined("prompt_changed")


def leases():
    for path in STATE.glob("*.lease"):
        try:
            yield path, data(path)
        except Declined:
            continue


def arm(owner, generation, server, pane, shell, serial, estimate, duration, action):
    if not GENERATION.fullmatch(generation) or server != "tmux-" + owner["server"]:
        raise Declined("prompt_changed")
    session, _ = attached(owner)
    panes = tmux(owner["socket"], "list-panes", "-t", session, "-s", "-F", "#{pane_id}").splitlines()
    if pane not in panes:
        raise Declined("prompt_changed")
    value, fields = pane_state(owner, pane)
    if fields[:2] != (shell, serial):
        raise Declined("prompt_changed")
    check_policy(fields, duration, action)
    seconds = int(estimate) or int(fields[2] if fields[2] != "-" else "0")
    deadline = int(fields[5]) + seconds
    if seconds < 1 or seconds > 86400 or not time.time() < deadline <= time.time() + 86400:
        raise Declined("expired")
    lease = lease_path(owner, pane, value)
    key = connection_key()
    token = secrets.token_hex(12)
    with guard():
        if data(owner_path()) != owner:
            raise Declined("prompt_changed")
        if generation in owner.get("cancelled", ()) or owner.get("retired"):
            return "cancelled"
        if lease.exists():
            return "armed"
        live = sum(1 for _, entry in leases() if entry["connection"] == key)
        if live >= 32:
            raise Declined("unavailable")
        store(lease, {"connection": key, "owner": owner, "pane": pane, "value": value, "deadline": deadline,
                      "token": token, "session": session, "generation": generation, "parameters": [duration, action]})
        try:
            subprocess.Popen([sys.executable, __file__, "expire", lease.name, token], start_new_session=True,
                             stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except OSError:
            lease.unlink(missing_ok=True)
            raise
    return "armed"


def expire(name, token):
    if not LEASE_NAME.fullmatch(name):
        return
    path = STATE / name
    try:
        lease = data(path)
        if lease["token"] != token:
            return
        while time.time() < lease["deadline"] - 5 and path.exists():
            if pane_state(lease["owner"], lease["pane"])[0] != lease["value"]:
                return
            time.sleep(min(10, max(0.02, lease["deadline"] - 5 - time.time())))
        while path.exists() and time.time() < lease["deadline"]:
            with guard(".handshake"):
                if not lease_current(path, token):
                    return
                status = handshake(lease["owner"], lease["pane"], lease["value"], True, path, token,
                                   lease.get("parameters"))
            if status != "client_present":
                break
            time.sleep(0.15)
    finally:
        with guard():
            if path.exists() and data(path)["token"] == token:
                path.unlink(missing_ok=True)


def rpc(operation, *arguments):
    if operation == "cancel":
        generation, = arguments
        if not GENERATION.fullmatch(generation):
            raise Declined("unavailable")
        key = connection_key()
        with guard():
            owner = data(owner_path())
            cancelled = set(owner.get("cancelled", ()))
            cancelled.add(generation)
            if len(cancelled) <= 64:
                owner["cancelled"] = sorted(cancelled)
            else:
                owner["retired"] = True
            store(owner_path(), owner)
            for path, lease in leases():
                if lease["connection"] == key and lease.get("generation") == generation:
                    path.unlink(missing_ok=True)
            ready_path().unlink(missing_ok=True)
        return "cancelled"
    if operation == "commit":
        return commit(*arguments)
    owner = data(owner_path())
    if operation == "arm":
        return arm(owner, *arguments)
    session, pane = attached(owner)
    if operation == "ack":
        value, fields = pane_state(owner, pane)
        warning, estimate = map(int, arguments)
        seconds = estimate or int(fields[2] if fields[2] != "-" else "0")
        remaining = int(fields[5]) + seconds - time.time()
        if not 0 < remaining <= warning:
            return "declined"
        with guard():
            lease_path(owner, pane, value).unlink(missing_ok=True)
        return "acknowledged " + " ".join(["tmux-" + owner["server"], pane, fields[0], fields[1]])
    if operation == "prepare":
        server, candidate, shell, serial, duration, action = arguments
        if server != "tmux-" + owner["server"]:
            raise Declined("prompt_changed")
        panes = tmux(owner["socket"], "list-panes", "-t", session, "-s", "-F", "#{pane_id}").splitlines()
        if candidate not in panes:
            raise Declined("prompt_changed")
        value, fields = pane_state(owner, candidate)
        if fields[:2] != (shell, serial):
            raise Declined("prompt_changed")
        check_policy(fields, duration, action)
        return prepare(dict(owner, session=session), candidate, value, fields, duration, action)
    if operation == "prepare_active":
        value, fields = pane_state(owner, pane)
        check_policy(fields, *arguments)
        return prepare(dict(owner, session=session, active=pane), pane, value, fields, *arguments)
    raise Declined("unavailable")


def guard(name=".guard"):
    handle = (STATE / name).open("a")
    expires = time.monotonic() + 0.3
    while True:
        try:
            fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
            return handle
        except BlockingIOError:
            if time.monotonic() >= expires:
                handle.close()
                raise Declined("unavailable") from None
            time.sleep(0.025)


def main():
    os.umask(0o077)
    STATE.mkdir(exist_ok=True, mode=0o700)
    identity = STATE.lstat()
    if not stat.S_ISDIR(identity.st_mode) or identity.st_uid != os.getuid() or identity.st_mode & 0o077:
        raise Declined("unavailable")
    command, *arguments = sys.argv[1:]
    if command == "attach":
        attach(*arguments)
    elif command == "expire":
        expire(*arguments)
    elif command in ("prepare", "prepare_active", "commit"):
        with guard(".handshake"):
            print("audatty-timeout-1 " + rpc(command, *arguments))
    else:
        print("audatty-timeout-1 " + rpc(command, *arguments))


if __name__ == "__main__":
    try:
        main()
    except Declined as failure:
        if len(sys.argv) > 1 and sys.argv[1] not in ("attach", "expire"):
            print("audatty-timeout-1 " + str(failure))
        else:
            sys.exit(1)
    except (OSError, ValueError, TypeError, KeyError, subprocess.TimeoutExpired):
        print("audatty-timeout-1 unavailable")
