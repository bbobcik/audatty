# AudaTTY shell timeout integration for interactive Bash 5.1 or later.
# Source this after your usual prompt setup. Review the selected function and hold duration.
if [[ $- != *i* || ${BASH_VERSINFO[0]} -lt 5 ||
      (${BASH_VERSINFO[0]} -eq 5 && ${BASH_VERSINFO[1]} -lt 1) ]] || ! shopt -q promptvars; then
    printf '%s\n' 'AudaTTY shell timeout integration needs interactive Bash 5.1 or later with promptvars enabled.' >&2
elif [[ ! -v __audatty_timeout_prompt_id ]]; then
    __audatty_timeout_prompt_id=0
    __audatty_timeout_shell="bash-${BASHPID}-${EPOCHREALTIME/./}"
    __audatty_timeout_server=-
    __audatty_timeout_pane=-
    __audatty_timeout_action=@@ACTION@@
    __audatty_timeout_duration=@@HOLD_SECONDS@@
    if [[ ${TMUX_PANE-} =~ ^%[0-9]{1,10}$ && ${TMUX-} =~ ,([0-9]+),[0-9]+$ ]]; then
        __audatty_timeout_server="tmux-${BASH_REMATCH[1]}"
        __audatty_timeout_pane=$TMUX_PANE
    fi

    __audatty_timeout_packet() {
        local osc=']8247;audatty-timeout;1;'$1';'$__audatty_timeout_server';'$__audatty_timeout_pane';'$__audatty_timeout_shell';'$__audatty_timeout_prompt_id$2
        if [[ $__audatty_timeout_pane == - ]]; then
            printf '\033%s\007' "$osc"
        else
            printf '\033Ptmux;\033\033%s\007\033\\' "$osc"
        fi
    }

    __audatty_timeout_emit() {
        __audatty_timeout_packet "$1" "${2-}" > /dev/tty
    }

    __audatty_timeout_prompt() {
        local result=$? timeout=- action=- duration=0
        if [[ ${TMOUT-} =~ ^[0-9]{1,10}$ ]] && (( 10#$TMOUT <= 2147483647 )); then
            timeout=$((10#$TMOUT))
        fi
        ((__audatty_timeout_prompt_id += 1))
        unset __audatty_timeout_left __audatty_timeout_secondary __audatty_timeout_armed __audatty_timeout_accepted
        if [[ ${__audatty_timeout_bindings-} == yes && -o emacs ]] &&
           [[ $__audatty_timeout_action == default || $(type -t "$__audatty_timeout_action") == function ]]; then
            action=$__audatty_timeout_action
            duration=$__audatty_timeout_duration
        fi
        __audatty_timeout_leave_marker=$(__audatty_timeout_packet leave '')
        __audatty_timeout_emit prompt ";$timeout;$duration;$action"
        return "$result"
    }

    __audatty_timeout_at_empty_prompt() {
        [[ $__audatty_timeout_prompt_id -gt 0 && ! -v __audatty_timeout_left &&
           ! -v __audatty_timeout_secondary && ! -v __audatty_timeout_accepted &&
           -v READLINE_LINE && -z $READLINE_LINE ]]
    }

    __audatty_timeout_probe() {
        unset __audatty_timeout_armed
        if __audatty_timeout_at_empty_prompt; then
            __audatty_timeout_armed=$EPOCHREALTIME
            __audatty_timeout_emit ready
        else
            __audatty_timeout_emit rejected
        fi
    }

    __audatty_timeout_dispatch() {
        bind -m emacs-standard -x '"\e[985~"::'
        local armed=${__audatty_timeout_armed-}
        unset __audatty_timeout_armed
        if [[ -n $armed ]] && __audatty_timeout_at_empty_prompt &&
            (( ${EPOCHREALTIME/./} - ${armed/./} < 2000000 )) &&
            bind -m emacs-standard '"\e[985~":accept-line'; then
            __audatty_timeout_accepted=yes
            READLINE_LINE=' __audatty_timeout_hold'
            READLINE_POINT=${#READLINE_LINE}
        else
            __audatty_timeout_emit rejected
        fi
    }

    __audatty_timeout_hold() {
        if [[ ${__audatty_timeout_accepted-} != yes ]]; then return 1; fi
        unset __audatty_timeout_accepted
        bind -m emacs-standard -x '"\e[985~"::'
        __audatty_timeout_emit started
        if [[ $__audatty_timeout_action == default ]]; then
            IFS= read -r -t "$__audatty_timeout_duration" -p 'Shell held. Press Enter to resume. ' _ || :
        elif [[ $(type -t "$__audatty_timeout_action") == function ]]; then
            "$__audatty_timeout_action" "$__audatty_timeout_duration"
        fi
    }

    # Mark continuation and accepted commands in the current shell during prompt expansion.
    PS2='${__audatty_timeout_secondary=}'${PS2-}
    PS0='${__audatty_timeout_left=${__audatty_timeout_leave_marker-}}'${PS0-}
    PROMPT_COMMAND=("${PROMPT_COMMAND[@]}" __audatty_timeout_prompt)

    # Use a no-op by default for the macro's final key.
    if [[ $__audatty_timeout_pane == - ]] && [[ -o emacs ]] &&
        bind -m emacs-standard -x '"\e[983~":__audatty_timeout_probe' &&
        bind -m emacs-standard -x '"\e[987~":__audatty_timeout_dispatch' &&
        bind -m emacs-standard -x '"\e[985~"::' &&
        bind -m emacs-standard '"\e[984~":"\e[987~\e[985~"'; then
        __audatty_timeout_bindings=yes
    fi
fi
