# Keep explicit authentication modes intact.
audatty_arg_pending=false
for audatty_arg do
    if "$audatty_arg_pending"; then audatty_arg_pending=false; continue; fi
    case "$audatty_arg" in
        --) break ;;
        --askpass|--stdin|--non-interactive) exec sudo "$@" ;;
        --user|--group|--host|--prompt|--chdir|--chroot|--role|--type|--close-from|--command-timeout|--other-user)
            audatty_arg_pending=true ;;
        --*) ;;
        -[ughpDRrtCTU]) audatty_arg_pending=true ;;
        -[ughpDRrtCTU]*) ;;
        -*[AnS]*) exec sudo "$@" ;;
        -*) ;;
        *) break ;;
    esac
done
umask 077
# Home is used because managed systems commonly mount /tmp with noexec.
audatty_dir=$(mktemp -d "${HOME:?HOME is unset}/.audatty-askpass.XXXXXXXXXX") || exit 1
trap 'rm -f -- "$audatty_dir/askpass"; rmdir -- "$audatty_dir"' 0
trap 'exit 1' HUP INT TERM
cat >"$audatty_dir/askpass" <<'AUDATTY_ASKPASS' || exit 1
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
chmod 700 "$audatty_dir/askpass" || exit 1
SUDO_ASKPASS="$audatty_dir/askpass" command sudo -A "$@"
