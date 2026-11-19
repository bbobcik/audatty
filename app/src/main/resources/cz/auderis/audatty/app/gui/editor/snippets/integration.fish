#~# audatty-snippet: shell-integration
#~# name: Enable AudaTTY Shell Integration
#~# description: Report the command lifecycle, exit status, and current directory.
#~# template-type: shell-integration
#~# install-type: installer
if test "$AUDATTY_INSTALL_PROTOCOL" = 1; and contains -- "$argv[1]" inspect apply
    exec audatty-install-preset startup
end
# Audatty interactive body
# AudaTTY integration for this interactive fish. Preserve the current prompt and hooks.
if not status is-interactive
    printf '%s\n' 'Run AudaTTY integration from an interactive fish prompt.' >&2
else if not functions -q __audatty_fish_directory
    set -g __audatty_fish_host (command hostname -f 2>/dev/null; or command hostname 2>/dev/null)
    function __audatty_fish_directory --on-event fish_prompt
        if string match -rq '^[a-zA-Z0-9.-]*$' -- "$__audatty_fish_host"
            set -l path (string escape --style=url -- "$PWD" | string replace -ai %2F /)
            printf '\033]7;file://%s%s\007' "$__audatty_fish_host" "$path"
        end
    end

    # fish with native prompt marking already emits command start and finish.
    set -l release (string split . -- $version)
    status test-feature mark-prompt
    set -l native_result $status
    set -l native_marks 0
    if test $native_result -eq 0; or begin; test $native_result -eq 2; and test $release[1] -ge 4; end
        set native_marks 1
    end
    if test $native_marks -eq 0
        function __audatty_fish_preexec --on-event fish_preexec
            printf '\033]133;C\007'
        end

        function __audatty_fish_postexec --on-event fish_postexec
            printf '\033]133;D;%d\007' $status
        end
    end

    # Older fish with native markers has A but no B. Fish 4.3 adds B and later versions supply both.
    if test $native_marks -eq 0; or begin; test $release[1] -eq 4; and test $release[2] -lt 3; end
        functions -c fish_prompt __audatty_original_fish_prompt

        function __audatty_restore_fish_status
            return $argv[1]
        end

        function fish_prompt --inherit-variable native_marks
            set -l result $status
            if test $native_marks -eq 0
                printf '\033]133;A\007'
            end
            __audatty_restore_fish_status $result
            __audatty_original_fish_prompt $argv
            printf '\033]133;B\007'
        end
    end
end
