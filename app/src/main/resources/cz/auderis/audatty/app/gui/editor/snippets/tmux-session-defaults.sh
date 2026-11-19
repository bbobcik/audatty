#!/bin/sh
#~# audatty-snippet: tmux-session-defaults
#~# name: tmux session defaults
#~# description: Enable mouse, 1-based numbering, 20,000 history lines and Ctrl+arrow pane switching.
#~# template-type: managed-config
#~# install-type: installer
@@MANAGED_CONFIG@@

write_settings() {
    cat <<'TMUX_SETTINGS'
set -g mouse on
set -g base-index 1
setw -g pane-base-index 1
set -g history-limit 20000
bind-key -n C-Left select-pane -L
bind-key -n C-Right select-pane -R
bind-key -n C-Up select-pane -U
bind-key -n C-Down select-pane -D
TMUX_SETTINGS
    # Probe a private server; never change the operator's running server.
    if command -v tmux >/dev/null 2>&1 && command -v timeout >/dev/null 2>&1; then
        passthrough=$( (
            probe=$(mktemp -d) || exit 1
            cleanup_probe() { tmux -S "$probe/socket" kill-server >/dev/null 2>&1 || :; rm -f "$probe/socket"; rmdir "$probe"; }
            trap cleanup_probe 0
            trap 'exit 1' HUP INT TERM
            timeout 5 env -u BASH_ENV -u ENV -u ZDOTDIR HOME="$probe" SHELL=/bin/sh \
                tmux -S "$probe/socket" -f /dev/null new-session -d -s audatty-probe 'exec /bin/sleep 10' >/dev/null 2>&1 || exit 1
            timeout 5 tmux -S "$probe/socket" show-options -g allow-passthrough >/dev/null 2>&1 || exit 1
            printf supported
        ) ) || passthrough=unavailable
        [ "$passthrough" != supported ] || printf 'set -g allow-passthrough on\n'
    fi
    for entry in tmux-256color screen-256color; do
        if infocmp "$entry" >/dev/null 2>&1; then
            printf 'set -g default-terminal "%s"\n' "$entry"
            break
        fi
    done
}

target=''
consider_config() {
    candidate=$1
    if [ -e "$candidate" ] || [ -L "$candidate" ]; then
        if [ -n "$target" ] && [ "$candidate" != "$target" ]; then
            # Replacing a directory entry updates symlink aliases but separates hard links.
            first=$(realpath "$target") && other=$(realpath "$candidate") && [ "$first" = "$other" ] ||
                fail "Found both $target and $candidate. Consolidate the tmux user configurations and retry."
            return 0
        fi
        target=$candidate
    fi
}
consider_config "$HOME/.tmux.conf"
case ${XDG_CONFIG_HOME:-} in /*) consider_config "$XDG_CONFIG_HOME/tmux/tmux.conf" ;; esac
consider_config "$HOME/.config/tmux/tmux.conf"
target=${target:-"$HOME/.tmux.conf"}
install_block "$target" tmux-session-defaults ''
printf 'Start a new tmux server, or use tmux source-file on %s to reload explicitly.\n' "$target"
