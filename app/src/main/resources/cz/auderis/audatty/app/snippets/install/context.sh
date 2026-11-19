context_capture() {
    account=$(id -un) && host=$(uname -n) && cwd=$(pwd -P) || return 1
    caller=${AUDATTY_CALLER_PID:-$PPID}
    case $caller in ''|*[!0-9]*) return 1 ;; esac
    [ -r "/proc/$caller/stat" ] && [ -r /proc/sys/kernel/random/boot_id ] || return 1
    shell=$(ps -p "$caller" -o comm= | awk '{print $1}')
    shell=${shell##*/}; shell=${shell#-}
    case $shell in bash|zsh|fish) ;; *) shell=unknown ;; esac
    zsh_root=${ZDOTDIR:-$HOME}
    fish_root=${XDG_CONFIG_HOME:-$HOME/.config}/fish
    case $shell in zsh) startup_root=$zsh_root ;; fish) startup_root=$fish_root ;; *) startup_root=$HOME ;; esac
    startup_root=${AUDATTY_STARTUP_ROOT:-$startup_root}
    shell_image=$(readlink "/proc/$caller/exe") || return 1
    shell_inode=$(stat -Lc '%d:%i' "/proc/$caller/exe") || return 1
    start=$(sed 's/.*) //' "/proc/$caller/stat" | awk '{print $20}')
    boot=$(cat /proc/sys/kernel/random/boot_id)
    fingerprint=$(printf '%s\n' "$boot" "$(id -u)" "$caller" "$start" "$shell" "$shell_image" "$shell_inode" "$HOME" "$cwd" "$startup_root" "$zsh_root" "$fish_root" "$(tty)" "${TMUX:-}" "${TMUX_PANE:-}" | sha256sum | awk '{print $1}')
}
context_hex() { printf '%s' "$1" | od -An -v -tx1 | tr -d ' \n'; }
discovery_main() {
    context_capture || return 1
    discovery_emit "8248;audatty-install;2;$run;$revision;discovery;1;0;context;$(context_hex "$account");$(context_hex "$host");$(context_hex "$HOME");$(context_hex "$shell");$(context_hex "$fingerprint");$(context_hex "$cwd");$(context_hex "$startup_root")"
    discovery_emit "8248;audatty-install;2;$run;$revision;discovery;2;0;end"
}
discovery_emit() {
    if [ -n "${TMUX:-}" ]; then printf '\033Ptmux;\033\033]%s\007\033\\' "$1";
    else printf '\033]%s\007' "$1"; fi
}
