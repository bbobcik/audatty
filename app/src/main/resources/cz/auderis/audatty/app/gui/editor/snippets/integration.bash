#~# audatty-snippet: shell-integration
#~# name: Enable AudaTTY Shell Integration
#~# description: Report the command lifecycle, exit status, and current directory. Bash 5.1 or later is required.
#~# template-type: shell-integration
#~# install-type: installer
if [ "${AUDATTY_INSTALL_PROTOCOL:-}" = 1 ]; then
    case ${1:-} in inspect|apply) exec audatty-install-preset startup ;; esac
fi
# Audatty interactive body
# AudaTTY integration for this interactive Bash (5.1+). Preserve the current prompt and hooks.
if [[ $- != *i* || ${BASH_VERSINFO[0]} -lt 5 ||
      (${BASH_VERSINFO[0]} -eq 5 && ${BASH_VERSINFO[1]} -lt 1) ]] || ! shopt -q promptvars; then
    printf '%s\n' 'AudaTTY integration needs interactive Bash 5.1 or later with promptvars enabled.' >&2
elif [[ -z ${__audatty_bash_start-} ]]; then
@@DIRECTORY_HOOK@@

    __audatty_bash_start=$'\033]133;C\007'
    __audatty_bash_before_prompt='\[\e]133;A\a\]'
    __audatty_bash_after_prompt='\[\e]133;B\a\]'

    __audatty_bash_finish() {
        local result=$?
        if [[ -n ${__audatty_bash_running-} ]]; then
            printf '\033]133;D;%d\007' "$result"
            unset __audatty_bash_running
        fi
        return "$result"
    }

    __audatty_bash_prompt() {
        local result=$?
        __audatty_report_directory
        # A theme may regenerate PS1 in its own prompt hook.
        if [[ $PS1 != "$__audatty_bash_before_prompt"*"$__audatty_bash_after_prompt" ]]; then
            PS1="$__audatty_bash_before_prompt$PS1$__audatty_bash_after_prompt"
        fi
        return "$result"
    }

    # PS0 expands once when Bash accepts a complete command. Its expansion also remembers that it ran.
    PS0=${PS0-}'${__audatty_bash_running:=$__audatty_bash_start}'
    PROMPT_COMMAND=(__audatty_bash_finish "${PROMPT_COMMAND[@]}" __audatty_bash_prompt)
fi
