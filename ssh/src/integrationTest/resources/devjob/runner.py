"""A bounded supervisor for the AudaTTY disposable SSH development fixture."""

import json
import os
from pathlib import Path
import queue
import struct
import subprocess
import sys
import tempfile
import threading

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


def emit(instance, operation, sequence, kind, text=None, status=None):
    data = json.dumps({"version": 1, "instanceId": instance, "operationId": operation,
                       "sequence": sequence, "kind": kind, "text": text,
                       "exitStatus": status}).encode("utf-8")
    sys.stdout.buffer.write(struct.pack(">I", len(data)) + data)
    sys.stdout.buffer.flush()


def capture(pipe, result):
    kept = bytearray()
    while chunk := pipe.read(8192):
        kept.extend(chunk[:max(0, 8192 - len(kept))])
    result.append(kept.decode("utf-8", errors="replace"))


def supervise():
    hello = REQUESTS.get()
    if not isinstance(hello, dict) or hello.get("version") != 1 or hello.get("kind") != "HELLO":
        return
    workspace = ROOT.resolve(strict=True)
    cwd = (workspace / hello["relativeDirectory"]).resolve(strict=True)
    if not cwd.is_dir() or not cwd.is_relative_to(workspace):
        return
    instance = hello["instanceId"]
    sequence = 0

    def event(operation, kind, text=None, status=None):
        nonlocal sequence
        sequence += 1
        emit(instance, operation, sequence, kind, text, status)

    with tempfile.TemporaryDirectory(prefix="audatty-dev-") as private:
        env = {"PATH": "/usr/bin:/bin", "LANG": "C", "HOME": private,
               "HISTFILE": str(Path(private) / "bash_history")}
        Path(env["HISTFILE"]).touch(mode=0o600)
        event(hello["operationId"], "READY")
        while request := REQUESTS.get():
            if request.get("version") != 1 or request.get("instanceId") != instance:
                return
            operation = request["operationId"]
            if request["kind"] == "STOP":
                event(operation, "CANCELLED")
                return
            if request["kind"] != "RUN" or request.get("recipeId") not in RECIPES:
                return
            script = "/opt/audatty-dev/" + RECIPES[request["recipeId"]]
            with subprocess.Popen(["/bin/bash", "--noprofile", "--norc", script],
                                  stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                                  stderr=subprocess.PIPE, cwd=cwd, env=env) as child:
                stdout, stderr = [], []
                readers = [threading.Thread(target=capture, args=(child.stdout, stdout)),
                           threading.Thread(target=capture, args=(child.stderr, stderr))]
                for reader in readers:
                    reader.start()
                try:
                    event(operation, "STARTED")
                    while child.poll() is None:
                        try:
                            control = REQUESTS.get(timeout=0.05)
                        except queue.Empty:
                            continue
                        child.kill()
                        child.wait()
                        if control and control.get("kind") == "STOP" and control.get("instanceId") == instance:
                            event(operation, "CANCELLED")
                        return
                finally:
                    if child.poll() is None:
                        child.kill()
                    child.wait()
                    for reader in readers:
                        reader.join()
                for kind, output in (("STDOUT", stdout), ("STDERR", stderr)):
                    if output and output[0]:
                        # Chunk before JSON encoding to preserve the frame-size contract.
                        for index in range(0, len(output[0]), 2048):
                            event(operation, kind, output[0][index:index + 2048])
                event(operation, "COMPLETED", status=child.returncode)


if __name__ == "__main__":
    threading.Thread(target=read_requests, daemon=True).start()
    try:
        supervise()
    except (ValueError, OSError, KeyError, TypeError):
        sys.exit(2)
