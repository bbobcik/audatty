"""Exercise Command Editor drafts in disposable Linux homes and a private tmux server."""
import fcntl
import os
from pathlib import Path
import pty
import shutil
import struct
import subprocess
import sys
import tempfile
import termios
import time


def run(argv, env, *, success=True):
    result = subprocess.run(argv, cwd=env["HOME"], env=env, capture_output=True, text=True, timeout=10)
    assert (result.returncode == 0) == success, (argv[0:2], result.returncode, result.stdout, result.stderr)
    return result.stdout if success else result.stderr


def install(drafts, shell, preset, env, *, success=True):
    flags = {"bash": ["--noprofile", "--norc"], "zsh": ["-f"], "fish": ["--no-config"]}
    return run([shell, *flags[shell], "-c", (drafts / (preset + ".draft")).read_text()], env, success=success)


def verify_file(drafts, shell, env, preset, path):
    apply = lambda **kw: install(drafts, shell, preset, env, **kw)
    begin, end = f"# >>> Audatty {preset} >>>", f"# <<< Audatty {preset} <<<"
    message = apply()
    assert str(path) in message and begin in message and end in message, message
    fresh = path.read_bytes()
    assert fresh.count(begin.encode()) == fresh.count(end.encode()) == 1
    assert path.stat().st_mode & 0o777 == 0o600
    stat = path.stat()
    assert "Already installed" in apply() and path.stat().st_ino == stat.st_ino
    assert path.stat().st_mtime_ns == stat.st_mtime_ns and path.read_bytes() == fresh
    path.write_bytes(b"# account setting")
    path.chmod(0o640)
    apply()
    assert path.read_bytes().startswith(b"# account setting\n" + begin.encode())
    before = f"# prefix\r\n{begin}\r\nold setting\r\n{end}\r\n# unterminated suffix"
    path.write_bytes(before.encode())
    apply()
    assert path.read_bytes().startswith(b"# prefix\r\n") and path.read_bytes().endswith(b"# unterminated suffix")
    assert b"old setting" not in path.read_bytes() and path.stat().st_mode & 0o777 == 0o640
    for damaged in (begin, end, end + "\n" + begin, begin + "\n" + end + "\n" + begin):
        path.write_text(damaged)
        assert "Repair" in apply(success=False)
        assert path.read_text() == damaged
    path.write_bytes(fresh)


def verify_readline(drafts, shell, env, home):
    preset = "readline-editing"
    path = home / ".inputrc"
    verify_file(drafts, shell, env, preset, path)
    if os.access("/etc/inputrc", os.R_OK):
        assert path.read_text().startswith("$include /etc/inputrc\n")
    settings = run(["bash", "--norc", "-i", "-c", "bind -v; bind -p"], env).replace(r"\M-", r"\e")
    for option in ("completion-ignore-case", "completion-map-case", "mark-symlinked-directories", "skip-completed-text"):
        assert f"set {option} on" in settings
    for key, action in ((r"\e[A", "history-search-backward"), (r"\eOA", "history-search-backward"),
                        (r"\e[B", "history-search-forward"), (r"\eOB", "history-search-forward"),
                        (r"\eOH", "beginning-of-line"), (r"\eOF", "end-of-line"),
                        (r"\e[1;5D", "backward-word"), (r"\e[1;5C", "forward-word")):
        assert f'"{key}": {action}' in settings, (key, action, [s for s in settings.splitlines() if action in s or key in s])
    custom = home / "input rc"
    custom.write_text('set editing-mode vi\n"\\e[A": forward-char\n')
    link = home / "linked-input"
    link.symlink_to(custom)
    install(drafts, shell, preset, {**env, "INPUTRC": "./linked-input"})
    assert link.is_symlink() and "$include /etc/inputrc" not in custom.read_text()
    vi = run(["bash", "--norc", "-i", "-c", "bind -m vi-insert -p"], {**env, "INPUTRC": str(link)})
    assert r'"\e[A": forward-char' in vi.replace(r"\M-", r"\e")
    link.unlink()
    link.symlink_to(home / "missing-input")
    assert "Repair" in install(drafts, shell, preset, {**env, "INPUTRC": str(link)}, success=False)
    assert link.is_symlink() and not link.exists()


def wait_for(check):
    until = time.monotonic() + 4
    while time.monotonic() < until:
        if check():
            return
        time.sleep(0.03)
    assert check()


def verify_tmux_keys(env, home, conf):
    argv = ["tmux", "-S", str(home / "tmux.sock")]
    def tmux(*args):
        return run([*argv, *args], env).strip()
    tmux("-f", str(conf), "new-session", "-d", "-s", "check", "-x", "80", "-y", "24")
    try:
        for key, value in (("mouse", "on"), ("base-index", "1"), ("pane-base-index", "1"), ("history-limit", "20000")):
            assert tmux("show-options", "-gv", key) == value, key
        for key, direction in (("Left", "L"), ("Right", "R"), ("Up", "U"), ("Down", "D")):
            assert "select-pane -" + direction in tmux("list-keys", "-T", "root", "C-" + key)
        left = tmux("display-message", "-p", "#{pane_id}")
        right = tmux("split-window", "-h", "-d", "-P", "-F", "#{pane_id}")
        assert left == tmux("display-message", "-p", "#{pane_id}")
        master, slave = pty.openpty()
        try:
            fcntl.ioctl(slave, termios.TIOCSWINSZ, struct.pack("HHHH", 24, 80, 0, 0))
            client = subprocess.Popen([*argv, "attach", "-t", "check"], env=env, stdin=slave, stdout=slave, stderr=slave)
            try:
                wait_for(lambda: tmux("list-clients") != "")
                os.write(master, b"\x1b[1;5C")
                wait_for(lambda: tmux("display-message", "-p", "#{pane_id}") == right)
            finally:
                client.terminate()
                client.wait(timeout=4)
        finally:
            os.close(master)
            os.close(slave)
    finally:
        tmux("kill-server")


def verify_tmux(drafts, shell, env, home):
    preset = "tmux-session-defaults"
    conf = home / ".tmux.conf"
    verify_file(drafts, shell, env, preset, conf)
    verify_tmux_keys(env, home, conf)
    xdg = home / "my config/tmux/tmux.conf"
    xdg.parent.mkdir(parents=True)
    xdg.write_text("# custom\n")
    env = {**env, "XDG_CONFIG_HOME": str(xdg.parents[1])}
    before = conf.read_bytes()
    assert "Found both" in install(drafts, shell, preset, env, success=False)
    assert conf.read_bytes() == before and xdg.read_text() == "# custom\n"
    xdg.unlink()
    xdg.hardlink_to(conf)
    assert "Found both" in install(drafts, shell, preset, env, success=False)
    assert conf.samefile(xdg) and xdg.read_bytes() == before
    xdg.unlink()
    xdg.symlink_to(conf)
    conf.write_text("# personal settings\n")
    install(drafts, shell, preset, env)
    assert xdg.is_symlink() and conf.read_text().startswith("# personal settings\n# >>> Audatty")
    xdg.unlink()
    xdg.write_text("# custom\n")
    conf.unlink()
    tools = home / "tools"
    tools.mkdir()
    infocmp = tools / "infocmp"
    infocmp.write_text('#!/bin/sh\n[ "$1" = "$TEST_TERMINFO" ]\n')
    infocmp.chmod(0o700)
    for term in ("tmux-256color", "screen-256color", "missing"):
        install(drafts, shell, preset, {**env, "PATH": str(tools) + ":" + env["PATH"], "TEST_TERMINFO": term})
        settings = xdg.read_text()
        assert not conf.exists() and settings.startswith("# custom\n")
        if term == "missing":
            assert "default-terminal" not in settings
        else:
            assert f'set -g default-terminal "{term}"' in settings


def verify_services(drafts, shell, env, home):
    stubs = home / "service-tools"
    stubs.mkdir()
    scripts = {"id": """printf '%s\\n' "$TEST_UID\"""", "sudo": 'echo sudo\nexec "$@"'}
    for tool in ("systemctl", "rc-service", "service"):
        scripts[tool] = f"""printf '%s\\n' {tool} "$@\""""
    for name, script in scripts.items():
        (stubs / name).write_text("#!/bin/sh\n" + script + "\n")
        (stubs / name).chmod(0o700)
    for name in ("sh", shell):
        (stubs / name).symlink_to(shutil.which(name, path=env["PATH"]))
    status = {"systemd": ["systemctl", "status", "--no-pager", "web server"],
              "openrc": ["rc-service", "web server", "status"]}
    restart = {"systemd": ["systemctl", "restart", "web server"],
               "openrc": ["rc-service", "web server", "restart"]}
    for manager in ("systemd", "openrc", "upstart", "sysvinit"):
        for action, commands in (("status", status), ("restart", restart)):
            command = commands.get(manager, ["service", "web server", action])
            preset = f"service-{action}-{manager}"
            for uid, expected in (("1000", ["sudo", *command]), ("0", command)):
                output = install(drafts, shell, preset, {**env, "PATH": str(stubs), "TEST_UID": uid})
                assert output.splitlines() == expected, (preset, uid, output)
    (stubs / "sudo").unlink()
    output = install(drafts, shell, "service-restart-systemd", {**env, "PATH": str(stubs), "TEST_UID": "1000"})
    assert output.splitlines() == restart["systemd"], output


if __name__ == "__main__":
    drafts, shell = Path(sys.argv[1]).resolve(), sys.argv[2]
    with tempfile.TemporaryDirectory() as tmp:
        home = Path(tmp)
        env = {"PATH": os.environ["PATH"], "TERM": "xterm-256color", "HOME": tmp,
               "SHELL": "/bin/sh", "LC_ALL": "C", "XDG_CONFIG_HOME": str(home / ".config")}
        assert install(drafts, shell, "transport", env) == (drafts / "transport.expected").read_text()
        verify_readline(drafts, shell, env, home)
        verify_tmux(drafts, shell, env, home)
        verify_services(drafts, shell, env, home)
        print(f"{shell}: transport, file preservation, Readline bindings, tmux settings, live Ctrl+Right "
              "and service commands passed")
