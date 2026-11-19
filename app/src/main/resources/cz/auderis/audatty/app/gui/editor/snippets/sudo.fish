#~# audatty-snippet: sudo-askpass
#~# name: Enable sudo Askpass
#~# description: Enable askpass for sudo in this interactive shell.
#~# template-type: sudo-askpass
# Install for this interactive fish shell. Undo with: functions -e sudo
if functions -q sudo
    printf '%s\n' 'sudo already has an alias or function. Review the existing setup before replacing it.' >&2
else
    function sudo
        command sh -c @@SUDO_BODY@@ audatty-sudo $argv
    end
    printf '%s\n' 'Askpass enabled for sudo in this shell.'
end
