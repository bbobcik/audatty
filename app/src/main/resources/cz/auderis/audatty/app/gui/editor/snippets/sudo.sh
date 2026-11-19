#~# audatty-snippet: sudo-askpass
#~# name: Enable sudo Askpass
#~# description: Enable desktop sudo with terminal fallback in this shell.
#~# template-type: sudo-askpass
#~# install-type: installer
if [ "${AUDATTY_INSTALL_PROTOCOL:-}" = 1 ]; then
    case ${1:-} in inspect|apply) exec audatty-install-preset startup ;; esac
fi
# Audatty interactive body
# Install for this interactive shell. Undo with: unalias sudo; unset -f _audatty_sudo
if alias sudo >/dev/null 2>&1 || case "$(LC_ALL=C command -V sudo 2>/dev/null)" in *function*) true;; *) false;; esac; then
    printf '%s\n' 'sudo already has an alias or function. Review the existing setup before replacing it.' >&2
else
    _audatty_sudo() (
@@SUDO_BODY@@
    )
    alias sudo='_audatty_sudo'
    printf '%s\n' 'Audatty desktop sudo enabled for this shell; terminal sudo is used when unavailable.'
fi
