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
