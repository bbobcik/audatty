#!/bin/sh
#~# audatty-snippet: readline-editing
#~# name: Readline editing and completion
#~# description: Set completion preferences and Emacs-mode history, line and word navigation.
#~# template-type: managed-config
#~# install-type: installer
@@MANAGED_CONFIG@@

write_settings() {
    cat <<'READLINE_SETTINGS'
set completion-ignore-case on
set completion-map-case on
set mark-symlinked-directories on
set skip-completed-text on
$if mode=emacs
"\e[A": history-search-backward
"\eOA": history-search-backward
"\e[B": history-search-forward
"\eOB": history-search-forward
"\e[H": beginning-of-line
"\eOH": beginning-of-line
"\e[1~": beginning-of-line
"\e[F": end-of-line
"\eOF": end-of-line
"\e[4~": end-of-line
"\e[1;5D": backward-word
"\e[1;5C": forward-word
$endif
READLINE_SETTINGS
}

target=${INPUTRC:-"$HOME/.inputrc"}
case $target in
    '~/'*) target=$HOME/${target#??} ;;
    /*) ;;
    *) target=$PWD/$target ;;
esac
if [ -e /etc/inputrc ] && [ "$target" -ef /etc/inputrc ]; then
    fail "INPUTRC selects the system configuration. Select a per-user INPUTRC and retry."
fi
preamble=''
if [ "$target" = "$HOME/.inputrc" ] && [ -r /etc/inputrc ]; then
    preamble='$include /etc/inputrc'
fi
install_block "$target" readline-editing "$preamble"
printf '%s\n' 'Reopen the Readline application to activate the settings.'
