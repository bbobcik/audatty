#~# audatty-snippet: sudo-askpass
#~# name: Enable sudo Askpass
#~# description: Enable desktop sudo with terminal fallback in this shell.
#~# template-type: sudo-askpass
#~# install-type: installer
if test "$AUDATTY_INSTALL_PROTOCOL" = 1; and contains -- "$argv[1]" inspect apply
    exec audatty-install-preset startup
end
# Audatty interactive body
# Install for this interactive fish shell. Undo with: functions -e sudo
if functions -q sudo
    printf '%s\n' 'sudo already has an alias or function. Review the existing setup before replacing it.' >&2
else
    function sudo
        command sh -c @@SUDO_BODY@@ audatty-sudo $argv
    end
    printf '%s\n' 'Audatty desktop sudo enabled for this shell; terminal sudo is used when unavailable.'
end
