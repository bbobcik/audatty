#~# audatty-snippet: color-prompt
#~# name: Apply Color Prompt Preset
#~# description: Set a truecolor preset for the interactive prompt.
#~# template-type: none
#~# install-type: installer
if [ "${AUDATTY_INSTALL_PROTOCOL:-}" = 1 ]; then
    case ${1:-} in inspect|apply) exec audatty-install-preset startup ;; esac
fi
# Audatty interactive body
# Zsh prompt for the current shell with truecolor identity, directory, and error status.
if [[ -o interactive ]]; then
    PROMPT='%F{#47ae8b}%n@%m%f %F{#649ced}%~%f %(?..%F{#d16969}[%?]%f )%# '
fi
