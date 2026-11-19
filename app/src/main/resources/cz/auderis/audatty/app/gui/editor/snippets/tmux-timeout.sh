#~# audatty-snippet: tmux-timeout
#~# name: Install tmux Timeout Companion
#~# description: Install the optional Python 3 helper for managed tmux holds.
#~# template-type: tmux-timeout
#~# install-type: installer
# Install the reviewed AudaTTY helper for this account.
(
    write_companion() {
        cat <<'AUDATTY_TIMEOUT_COMPANION'
@@COMPANION@@
AUDATTY_TIMEOUT_COMPANION
    }
    if [ "${AUDATTY_INSTALL_PROTOCOL:-}" = 1 ] && [ "${1:-}" = "${AUDATTY_INSTALL_PHASE:-}" ]; then
        case ${1:-} in inspect|apply) write_companion | audatty-install-preset companion; exit $? ;; esac
    fi
    umask 077
    mkdir -p -- "$HOME/.local/bin" || exit
    target=$(mktemp "$HOME/.local/bin/.audatty-tmux-timeout.XXXXXXXX") || exit
    trap 'rm -f -- "$target"' EXIT
    write_companion >"$target" || exit
    chmod 700 -- "$target" && mv -f -- "$target" "$HOME/.local/bin/audatty-tmux-timeout"
)
