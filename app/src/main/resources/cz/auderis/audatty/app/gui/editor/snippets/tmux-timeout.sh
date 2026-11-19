#~# audatty-snippet: tmux-timeout
#~# name: Install tmux Timeout Companion
#~# description: Install the optional Python 3 helper for managed tmux holds.
#~# template-type: tmux-timeout
# Install the reviewed AudaTTY helper for this account.
(
    umask 077
    mkdir -p -- "$HOME/.local/bin" || exit
    target=$(mktemp "$HOME/.local/bin/.audatty-tmux-timeout.XXXXXXXX") || exit
    trap 'rm -f -- "$target"' EXIT
    cat > "$target" <<'AUDATTY_TIMEOUT_COMPANION'
@@COMPANION@@
AUDATTY_TIMEOUT_COMPANION
    chmod 700 -- "$target" && mv -f -- "$target" "$HOME/.local/bin/audatty-tmux-timeout"
)
