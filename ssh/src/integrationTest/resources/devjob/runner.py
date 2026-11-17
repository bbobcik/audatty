"""A bounded supervisor for the AudaTTY disposable SSH development fixture."""

import json
from pathlib import Path
import queue
import struct
import subprocess
import sys
import tempfile
import threading
import time

ROOT = Path("/opt/audatty-dev/workspace")
RECIPES = {"fixture-prepare": "prepare.sh", "fixture-test": "test.sh"}
REQUESTS = queue.Queue(maxsize=4)


def read_requests():
    stream = sys.stdin.buffer
    try:
        while header := stream.read(4):
            length = struct.unpack(">I", header)[0]
            if not 0 < length <= 65536:
                return
            data = stream.read(length)
            if len(data) != length:
                return
            REQUESTS.put(json.loads(data))
    except (ValueError, OSError, struct.error):
        pass
    finally:
        REQUESTS.put(None)


def emit(instance, operation, sequence, kind, **values):
    data = json.dumps({"version": 2, "instanceId": instance, "operationId": operation,
                       "sequence": sequence, "kind": kind, **values}).encode("utf-8")
    sys.stdout.buffer.write(struct.pack(">I", len(data)) + data)
    sys.stdout.buffer.flush()


def capture(pipe, result):
    kept = bytearray()
    count = 0
    while chunk := pipe.read(8192):
        count += len(chunk)
        kept.extend(chunk[:max(0, 8192 - len(kept))])
    result.append((kept.decode("utf-8", errors="replace"), count))


def supervise():
    hello = REQUESTS.get()
    if not isinstance(hello, dict) or hello.get("version") != 2 or hello.get("kind") != "HELLO":
        return
    workspace = ROOT.resolve(strict=True)
    cwd = (workspace / hello["relativeDirectory"]).resolve(strict=True)
    if not cwd.is_dir() or not cwd.is_relative_to(workspace):
        return
    instance = hello["instanceId"]
    sequence = 0

    def event(operation, kind, **values):
        nonlocal sequence
        sequence += 1
        emit(instance, operation, sequence, kind, **values)

    def current(request):
        return isinstance(request, dict) and request.get("version") == 2 and request.get("instanceId") == instance

    with tempfile.TemporaryDirectory(prefix="audatty-dev-") as private:
        env = {"PATH": "/usr/bin:/bin", "LANG": "C", "HOME": private,
               "HISTFILE": str(Path(private) / "bash_history")}
        Path(env["HISTFILE"]).touch(mode=0o600)
        event(hello["operationId"], "READY")
        while request := REQUESTS.get():
            if not current(request):
                return
            operation = request["operationId"]
            if request["kind"] == "STOP":
                event(operation, "CANCELLED")
                return
            if request["kind"] != "RUN" or request.get("recipeId") not in RECIPES:
                return
            deadline = time.monotonic() + 60
            script = "/opt/audatty-dev/" + RECIPES[request["recipeId"]]
            with subprocess.Popen(["/bin/bash", "--noprofile", "--norc", script],
                                  stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                                  stderr=subprocess.PIPE, cwd=cwd, env=env) as child:
                stdout, stderr = [], []
                readers = [threading.Thread(target=capture, args=(child.stdout, stdout), daemon=True),
                           threading.Thread(target=capture, args=(child.stderr, stderr), daemon=True)]
                for reader in readers:
                    reader.start()
                stop = None
                try:
                    event(operation, "STARTED")
                    while child.poll() is None:
                        remaining = deadline - time.monotonic()
                        if remaining <= 0:
                            stop = "DEADLINE_EXCEEDED"
                            break
                        try:
                            control = REQUESTS.get(timeout=min(0.05, remaining))
                        except queue.Empty:
                            continue
                        if not current(control) or control.get("kind") != "STOP" or control.get("operationId") != operation:
                            return
                        # A reaped normal completion wins over a concurrent stop.
                        if child.poll() is None:
                            stop = "STOPPED"
                        break
                finally:
                    if child.poll() is None:
                        try:
                            child.kill()
                        except ProcessLookupError:
                            pass
                    child.wait(timeout=1)
                drain_deadline = time.monotonic() + 0.5
                for reader in readers:
                    reader.join(timeout=max(0, drain_deadline - time.monotonic()))
                if not stdout or not stderr:
                    return
                for kind, output in (("STDOUT", stdout[0][0]), ("STDERR", stderr[0][0])):
                    for index in range(0, len(output), 2048):
                        event(operation, kind, text=output[index:index + 2048])
                out_count, err_count = stdout[0][1], stderr[0][1]
                final = {"stdoutBytes": out_count, "stderrBytes": err_count,
                         "stdoutTruncated": out_count > 8192, "stderrTruncated": err_count > 8192}
                if stop is not None:
                    event(operation, "CANCELLED", cause=stop, **final)
                    return
                if request["recipeId"] == "fixture-test" and child.returncode == 64:
                    event(operation, "BLOCKED", cause="UNSUPPORTED_INPUT", **final)
                else:
                    event(operation, "COMPLETED", exitStatus=child.returncode, **final)


if __name__ == "__main__":
    threading.Thread(target=read_requests, daemon=True).start()
    try:
        supervise()
    except (ValueError, OSError, KeyError, TypeError, subprocess.TimeoutExpired):
        sys.exit(2)
