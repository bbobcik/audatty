# Send this function definition once to a POSIX interactive shell.
# Then run audatty_sudo COMMAND [ARG ...] at that shell prompt.
audatty_sudo() (
    umask 077
    helper_dir=$(mktemp -d /tmp/audatty-askpass.XXXXXXXXXX) || exit 1
    trap 'rm -f -- "$helper_dir/askpass"; rmdir -- "$helper_dir"' 0
    trap 'exit 1' HUP INT TERM

    cat >"$helper_dir/askpass" <<'AUDATTY_ASKPASS' || exit 1
#!/bin/sh
exec 3<>/dev/tty || exit 1
saved_tty=$(stty -g <&3) || exit 1
trap 'stty "$saved_tty" <&3; printf "\n" >&3' 0
trap 'exit 1' HUP INT TERM
stty -echo <&3 || exit 1
printf 'sudo password: ' >&3
IFS= read -r secret <&3 || exit 1
printf '%s\n' "$secret"
AUDATTY_ASKPASS

    chmod 700 "$helper_dir/askpass" || exit 1
    SUDO_ASKPASS="$helper_dir/askpass" command sudo -A "$@"
)
