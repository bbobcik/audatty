set -eu
encode() { printf '%s' "$1" | od -An -v -tx1 | tr -d ' \n'; }
shell=$(ps -p "$PPID" -o comm= 2>/dev/null | awk '{print $1}')
shell=${shell##*/}; shell=${shell#-}
case $shell in bash|zsh|fish) ;; *) shell=unknown ;; esac
frame="8248;audatty-install;1;$1;1;1;0;ready;$(encode "$(id -un)");$(encode "$(uname -n)");$(encode "$HOME");$(encode "$shell")"
if [ -n "${TMUX:-}" ]; then printf '\033Ptmux;\033\033]%s\007\033\\' "$frame"; else printf '\033]%s\007' "$frame"; fi
