#~# audatty-snippet: shell-integration
#~# name: Enable AudaTTY Shell Integration
#~# description: Report the command lifecycle, exit status, and current directory.
#~# template-type: shell-integration
#~# install-type: installer
if [ "${AUDATTY_INSTALL_PROTOCOL:-}" = 1 ]; then
    case ${1:-} in inspect|apply) exec audatty-install-preset startup ;; esac
fi
# Audatty interactive body
# AudaTTY integration for this interactive Zsh. Preserve the current prompt and hooks.
if [[ ! -o interactive ]]; then
    printf '%s\n' 'Run AudaTTY integration from an interactive Zsh prompt.' >&2
elif [[ -z ${__audatty_zsh_before_prompt-} ]]; then
@@DIRECTORY_HOOK@@

    __audatty_zsh_before_prompt=$'%{\033]133;A\007%}'
    __audatty_zsh_after_prompt=$'%{\033]133;B\007%}'

    __audatty_zsh_preexec() {
        printf '\033]133;C\007'
        __audatty_zsh_running=1
    }

    __audatty_zsh_precmd() {
        local result=$?
        if [[ -n ${__audatty_zsh_running-} ]]; then
            printf '\033]133;D;%d\007' "$result"
            unset __audatty_zsh_running
        fi
        __audatty_report_directory
        if [[ $PROMPT != "$__audatty_zsh_before_prompt"*"$__audatty_zsh_after_prompt" ]]; then
            PROMPT="$__audatty_zsh_before_prompt$PROMPT$__audatty_zsh_after_prompt"
        fi
    }

    autoload -Uz add-zsh-hook
    add-zsh-hook preexec __audatty_zsh_preexec
    add-zsh-hook precmd __audatty_zsh_precmd
fi
