"""Install and repeat the real rendered catalog in disposable accounts. Requires each interpreter."""
import os
from pathlib import Path
import pty
import select
import signal
import subprocess
import sys
import tempfile
import time

def install(script, home, before_apply=None, failure=None, failure_before_approval=False):
    pid, fd = pty.fork()
    if pid == 0:
        os.chdir(home)
        os.environ.update(HOME=str(home), TMPDIR=str(home / "scratch"))
        for key in ("XDG_CONFIG_HOME", "INPUTRC", "ZDOTDIR", "TMUX"):
            os.environ.pop(key, None)
        os.execv("/bin/sh", ["sh", str(script)])
    pending = b""
    deadline = time.monotonic() + 25
    approved = False
    try:
        while time.monotonic() < deadline:
            if not select.select([fd], [], [], .5)[0]:
                continue
            try:
                pending += os.read(fd, 65536)
            except OSError:
                break
            if not approved and b"press Enter to cancel: " in pending:
                if before_apply:
                    before_apply()
                os.write(fd, b"apply 12345678\r")
                approved = True
        else:
            os.kill(pid, signal.SIGKILL)
        _, status = os.waitpid(pid, 0)
        if failure:
            assert (approved or failure_before_approval) and os.waitstatus_to_exitcode(status) == 1 and b";failure;" + failure in pending, pending[-1500:]
        else:
            assert approved and os.waitstatus_to_exitcode(status) == 0 and b";0;end" in pending, pending[-1500:]
        return pending
    finally:
        os.close(fd)

generated = Path(sys.argv[1]).resolve()
for shell in ("bash", "zsh", "fish", "generic"):
    with tempfile.TemporaryDirectory() as tmp:
        home = Path(tmp)
        (home / "scratch").mkdir()
        script = generated / f"presets-{shell}.sh"
        install(script, home)
        files = {p.relative_to(home): (p.read_bytes(), p.stat().st_mode & 0o777)
                 for p in home.rglob("*") if p.is_file()}
        result = install(script, home)
        repeated = {p.relative_to(home): (p.read_bytes(), p.stat().st_mode & 0o777) for p in home.rglob("*") if p.is_file()}
        assert files == repeated, (shell, [(str(p), files.get(p), repeated.get(p)) for p in files.keys() | repeated.keys() if files.get(p) != repeated.get(p)])
        assert b";result;installed" not in result, shell
        if shell == "generic":
            assert b"completion-ignore-case" in files[Path(".inputrc")][0]
            assert b"set -g mouse on" in files[Path(".tmux.conf")][0]
        else:
            startup = {"bash": ".bashrc", "zsh": ".zshrc", "fish": ".config/fish/config.fish"}[shell]
            body = files[Path(startup)][0]
            assert body.index(b">>> Audatty color-prompt") < body.index(b">>> Audatty shell-integration")
            assert files[Path(".ssh/authorized_keys")][0].count(b"AAAAFixture") == 1
            if shell == "bash":
                assert body.index(b">>> Audatty shell-integration") < body.index(b">>> Audatty timeout")
                assert files[Path(".local/bin/audatty-tmux-timeout")][1] == 0o700
            env = dict(os.environ, HOME=str(home), ZDOTDIR=str(home), XDG_CONFIG_HOME=str(home / ".config"))
            command = 'printf fixture'
            if shell != "fish":
                command = '. "$HOME/' + startup + '"; ' + command
            check = subprocess.run([shell, "-c", command], env=env, capture_output=True, check=True)
            assert check.stdout == b"fixture" and check.stderr == b"", (shell, check.stdout, check.stderr)
            command = {"bash": "declare -F __audatty_bash_prompt", "zsh": "typeset -f __audatty_zsh_preexec",
                       "fish": "functions -q __audatty_fish_directory"}[shell]
            subprocess.run([shell, "-ic", command], env=env, capture_output=True, check=True)
        print(shell, "installed and repeated", flush=True)

with tempfile.TemporaryDirectory() as tmp:
    home = Path(tmp)
    (home / "scratch").mkdir()
    for name in ("timeout", "shell-integration", "color-prompt"):
        install(generated / f"bash-{name}.sh", home)
    body = (home / ".bashrc").read_bytes()
    assert body.index(b">>> Audatty color-prompt") < body.index(b">>> Audatty shell-integration") < body.index(b">>> Audatty timeout")
    directory = home / ".ssh"
    directory.mkdir(mode=0o700)
    install(generated / "bash-public-key.sh", home, lambda: directory.chmod(0o770), b"target_changed")
    assert not (directory / "authorized_keys").exists()
    print("incremental startup order and changed SSH directory permissions passed", flush=True)
    result = install(generated / "partial.sh", home)
    assert b";1;effect-result;second;skipped" in result and b";1;result;partial" in result
    print("partial custom result retained both effect outcomes", flush=True)

with tempfile.TemporaryDirectory() as tmp:
    home = Path(tmp); (home / "scratch").mkdir()
    original = b"if then\n"; (home / ".bashrc").write_bytes(original)
    install(generated / "bash-shell-integration.sh", home, failure=b"invalid_report", failure_before_approval=True)
    assert (home / ".bashrc").read_bytes() == original
    print("saved script rejected invalid staged startup before approval", flush=True)
