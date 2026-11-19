#~# audatty-snippet: color-prompt
#~# name: Apply Color Prompt Preset
#~# description: Set a truecolor preset for the interactive prompt.
#~# template-type: none
#~# install-type: installer
if test "$AUDATTY_INSTALL_PROTOCOL" = 1; and contains -- "$argv[1]" inspect apply
    exec audatty-install-preset startup
end
# Audatty interactive body
# fish prompt for the current shell with truecolor and the last command's exit status.
if status is-interactive
    function fish_prompt
        set -l result $status
        set_color 47ae8b
        printf '%s@%s ' $USER (prompt_hostname)
        set_color 649ced
        printf '%s ' (prompt_pwd)
        if test $result -ne 0
            set_color d16969
            printf '[%s] ' $result
        end
        set_color normal
        printf '> '
    end
end
