#~# audatty-snippet: timeout
#~# name: Set Up Shell Timeout
#~# description: Load after Bash prompt hooks to report and hold idle prompts.
#~# template-type: shell-timeout
#~# install-type: installer
if [ "${AUDATTY_INSTALL_PROTOCOL:-}" = 1 ]; then
    case ${1:-} in inspect|apply) exec audatty-install-preset startup ;; esac
fi
# Audatty interactive body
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
        if [[ -x $HOME/.local/bin/audatty-tmux-timeout ]]; then
            __audatty_timeout_socket=${TMUX%,*}
            __audatty_timeout_socket=${__audatty_timeout_socket%,*}
        fi
    elif [[ -x $HOME/.local/bin/audatty-tmux-timeout ]]; then
        audatty_tmux() { "$HOME/.local/bin/audatty-tmux-timeout" attach "$@"; }
    fi

    __audatty_timeout_tmux() {
        command tmux -S "$__audatty_timeout_socket" "$@" 2>/dev/null
    }

    __audatty_timeout_request() {
        local request clients
        request=$(__audatty_timeout_tmux show-options -pqv -t "$__audatty_timeout_pane" @audatty_timeout_request) || return
        [[ $request =~ ^$__audatty_timeout_shell:$__audatty_timeout_prompt_id:([0-9a-f]{24}):(detached|client):([0-9]+):([0-9]{16})$ ]] ||
            return 1
        (( ${EPOCHREALTIME/./} < BASH_REMATCH[4] )) || return 1
        clients=$(__audatty_timeout_tmux list-clients -F '#{client_pid}') || return
        if [[ ${BASH_REMATCH[2]} == detached ]]; then
            [[ -z $clients ]] || return 1
        else
            [[ $clients == "${BASH_REMATCH[3]}" ]] || return 1
        fi
        (( ${EPOCHREALTIME/./} < BASH_REMATCH[4] )) || return 1
        printf '%s' "$request"
    }

    __audatty_timeout_reply() {
        if [[ $__audatty_timeout_pane == - ]]; then
            __audatty_timeout_emit "$1"
        elif [[ ${__audatty_timeout_nonce-} =~ ^[0-9a-f]{24}$ ]]; then
            __audatty_timeout_tmux set-option -p -t "$__audatty_timeout_pane" @audatty_timeout_response "$__audatty_timeout_nonce:$1"
            if [[ $1 == started ]]; then __audatty_timeout_emit started; fi
        fi
    }

    __audatty_timeout_clear_pane() {
        if [[ -n ${__audatty_timeout_pane_report-} ]]; then
            local current="#{==:#{@audatty_timeout_prompt},$__audatty_timeout_pane_report}"
            __audatty_timeout_tmux if-shell -F -t "$__audatty_timeout_pane" "$current" \
                "set-option -pu -t $__audatty_timeout_pane @audatty_timeout_prompt" || :
        fi
    }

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

    __audatty_timeout_clear_draft() {
        unset __audatty_timeout_draft __audatty_timeout_draft_point __audatty_timeout_draft_mark __audatty_timeout_draft_prompt
    }

    __audatty_timeout_prompt() {
        local result=$? timeout=- action=- duration=0
        if [[ ${TMOUT-} =~ ^[0-9]{1,10}$ ]] && (( 10#$TMOUT <= 2147483647 )); then
            timeout=$((10#$TMOUT))
        fi
        ((__audatty_timeout_prompt_id += 1))
        unset __audatty_timeout_left __audatty_timeout_secondary __audatty_timeout_armed __audatty_timeout_accepted
        unset __audatty_timeout_probed_draft
        unset __audatty_timeout_nonce __audatty_timeout_observed_request __audatty_timeout_pane_report
        if [[ -v __audatty_timeout_draft_prompt ]] &&
            (( __audatty_timeout_prompt_id != __audatty_timeout_draft_prompt + 1 )); then
            __audatty_timeout_clear_draft
        fi
        if [[ ${__audatty_timeout_bindings-} == yes && -o emacs ]] &&
           [[ $__audatty_timeout_action == default || $(type -t "$__audatty_timeout_action") == function ]]; then
            action=$__audatty_timeout_action
            duration=$__audatty_timeout_duration
        fi
        __audatty_timeout_leave_marker=$(__audatty_timeout_packet leave '')
        if [[ -n ${__audatty_timeout_socket-} && $duration != 0 ]]; then
            __audatty_timeout_pane_report="$__audatty_timeout_shell:$__audatty_timeout_prompt_id:$timeout:$duration:$action:$EPOCHSECONDS"
            __audatty_timeout_tmux set-option -p -t "$__audatty_timeout_pane" @audatty_timeout_prompt "$__audatty_timeout_pane_report" || :
        fi
        __audatty_timeout_emit prompt ";$timeout;$duration;$action"
        return "$result"
    }

    __audatty_timeout_at_holdable_prompt() {
        [[ $__audatty_timeout_prompt_id -gt 0 && ! -v __audatty_timeout_left &&
           ! -v __audatty_timeout_secondary && ! -v __audatty_timeout_accepted && -v READLINE_LINE ]] &&
            { (( ${#READLINE_LINE} == 0 )) ||
              [[ $__audatty_timeout_pane == - && $__audatty_timeout_action == default && $- != *x* ]]; }
    }

    __audatty_timeout_draft_is_unchanged() {
        if [[ ! -v __audatty_timeout_probed_draft ]]; then
            (( ${#READLINE_LINE} == 0 ))
        else
            [[ $- != *x* && $READLINE_LINE == "$__audatty_timeout_probed_draft" ]]
        fi
    }

    __audatty_timeout_probe() {
        unset __audatty_timeout_armed __audatty_timeout_nonce __audatty_timeout_observed_request
        unset __audatty_timeout_probed_draft
        if [[ $__audatty_timeout_pane != - ]]; then
            local request
            request=$(__audatty_timeout_request) || return
            [[ $request =~ :([0-9a-f]{24}): ]] || return
            __audatty_timeout_nonce=${BASH_REMATCH[1]}
            __audatty_timeout_observed_request=$request
        fi
        if __audatty_timeout_at_holdable_prompt; then
            if (( ${#READLINE_LINE} > 0 )); then __audatty_timeout_probed_draft=$READLINE_LINE; fi
            __audatty_timeout_armed=$EPOCHREALTIME
            __audatty_timeout_reply ready
        else
            __audatty_timeout_reply rejected
        fi
    }

    __audatty_timeout_dispatch() {
        bind -m emacs-standard -x '"\e[985~"::'
        local armed=${__audatty_timeout_armed-}
        unset __audatty_timeout_armed
        if [[ -n $armed ]] && __audatty_timeout_at_holdable_prompt && __audatty_timeout_draft_is_unchanged &&
            { [[ $__audatty_timeout_pane == - ]] ||
              [[ ${__audatty_timeout_observed_request-} == "$(__audatty_timeout_request)" ]]; } &&
            (( ${EPOCHREALTIME/./} - ${armed/./} < 2000000 )) &&
            bind -m emacs-standard '"\e[985~":accept-line'; then
            if (( ${#READLINE_LINE} > 0 )); then
                __audatty_timeout_draft=$READLINE_LINE
                __audatty_timeout_draft_point=$READLINE_POINT
                __audatty_timeout_draft_mark=${READLINE_MARK:-0}
                __audatty_timeout_draft_prompt=$__audatty_timeout_prompt_id
            fi
            __audatty_timeout_accepted=yes
            READLINE_LINE=' __audatty_timeout_hold'
            READLINE_POINT=${#READLINE_LINE}
        else
            __audatty_timeout_reply rejected
        fi
        unset __audatty_timeout_probed_draft
    }

    __audatty_timeout_restore_draft() {
        if [[ $- != *x* && -v __audatty_timeout_draft_prompt && -v READLINE_LINE &&
              ! -v __audatty_timeout_left && ! -v __audatty_timeout_secondary ]] &&
            (( __audatty_timeout_prompt_id == __audatty_timeout_draft_prompt + 1 &&
               ${#READLINE_LINE} == 0 )); then
            READLINE_LINE=$__audatty_timeout_draft
            READLINE_POINT=$__audatty_timeout_draft_point
            READLINE_MARK=$__audatty_timeout_draft_mark
            __audatty_timeout_clear_draft
        fi
    }

    __audatty_timeout_hold() {
        if [[ ${__audatty_timeout_accepted-} != yes ]]; then return 1; fi
        unset __audatty_timeout_accepted
        bind -m emacs-standard -x '"\e[985~"::'
        if [[ $__audatty_timeout_pane != - &&
              ${__audatty_timeout_observed_request-} != "$(__audatty_timeout_request)" ]]; then
            __audatty_timeout_reply rejected
            return 1
        fi
        __audatty_timeout_reply started
        builtin printf 'Shell hold started at %(%Y-%m-%d %H:%M:%S %z)T\n' -1
        if [[ $__audatty_timeout_action == default ]]; then
            IFS= read -r -t "$__audatty_timeout_duration" -p 'Shell held. Press Enter to resume. ' _ || :
        elif [[ $(type -t "$__audatty_timeout_action") == function ]]; then
            "$__audatty_timeout_action" "$__audatty_timeout_duration"
        fi
    }

    # Mark continuation and accepted commands in the current shell during prompt expansion.
    PS2='${__audatty_timeout_secondary=}'${PS2-}
    PS0='${__audatty_timeout_left=${__audatty_timeout_leave_marker-}}$(__audatty_timeout_clear_pane)'${PS0-}
    PROMPT_COMMAND=("${PROMPT_COMMAND[@]}" __audatty_timeout_prompt)

    # Use a no-op by default for the macro's final key.
    if [[ $__audatty_timeout_pane == - || -n ${__audatty_timeout_socket-} ]] && [[ -o emacs ]] &&
        bind -m emacs-standard -x '"\e[983~":__audatty_timeout_probe' &&
        bind -m emacs-standard -x '"\e[987~":__audatty_timeout_dispatch' &&
        bind -m emacs-standard -x '"\e[985~"::'; then
        if [[ $__audatty_timeout_pane == - && $__audatty_timeout_action == default ]]; then
            # The final macro key runs at the fresh prompt after the hold's plain read returns.
            if bind -m emacs-standard -x '"\e[986~":__audatty_timeout_restore_draft' &&
                bind -m emacs-standard '"\e[984~":"\e[987~\e[985~\e[986~"'; then
                __audatty_timeout_bindings=yes
            fi
        elif bind -m emacs-standard '"\e[984~":"\e[987~\e[985~"'; then
            __audatty_timeout_bindings=yes
        fi
    fi
fi
