# Keep explicit authentication modes intact.
audatty_arg_pending=false
for audatty_arg do
    if "$audatty_arg_pending"; then audatty_arg_pending=false; continue; fi
    case "$audatty_arg" in
        --) break ;;
        --stdin|--non-interactive) exec sudo "$@" ;;
        --user|--group|--host|--prompt|--chdir|--chroot|--role|--type|--close-from|--command-timeout|--other-user)
            audatty_arg_pending=true ;;
        --*) ;;
        -[ughpDRrtCTU]) audatty_arg_pending=true ;;
        -[ughpDRrtCTU]*) ;;
        -*[nS]*) exec sudo "$@" ;;
        -*) ;;
        *) break ;;
    esac
done
audatty_terminal_sudo() {
    audatty_left=$#
    audatty_options=true
    audatty_value=false
    while [ "$audatty_left" -gt 0 ]; do
        audatty_arg=$1; shift; audatty_left=$((audatty_left - 1))
        if "$audatty_value"; then audatty_value=false; set -- "$@" "$audatty_arg"; continue; fi
        if ! "$audatty_options"; then set -- "$@" "$audatty_arg"; continue; fi
        case "$audatty_arg" in
            --) audatty_options=false; set -- "$@" "$audatty_arg" ;;
            --askpass) ;;
            --user|--group|--host|--prompt|--chdir|--chroot|--role|--type|--close-from|--command-timeout|--other-user)
                audatty_value=true; set -- "$@" "$audatty_arg" ;;
            --*) set -- "$@" "$audatty_arg" ;;
            -?*)
                audatty_flags=${audatty_arg#-}; audatty_clean=
                while [ -n "$audatty_flags" ]; do
                    audatty_rest=${audatty_flags#?}; audatty_flag=${audatty_flags%"$audatty_rest"}
                    [ "$audatty_flag" = A ] || audatty_clean=$audatty_clean$audatty_flag
                    case "$audatty_flag" in
                        u|g|h|p|D|R|r|t|C|T|U)
                            audatty_clean=$audatty_clean$audatty_rest
                            [ -n "$audatty_rest" ] || audatty_value=true
                            break ;;
                    esac
                    audatty_flags=$audatty_rest
                done
                [ -z "$audatty_clean" ] || set -- "$@" "-$audatty_clean" ;;
            *) audatty_options=false; set -- "$@" "$audatty_arg" ;;
        esac
    done
    command sudo "$@"
}
if ! command -v python3 >/dev/null 2>&1; then
    audatty_terminal_sudo "$@"
    exit $?
fi
audatty_saved_umask=$(umask)
umask 077
# Home is used because managed systems commonly mount /tmp with noexec.
audatty_dir=$(mktemp -d "${HOME:?HOME is unset}/.audatty-askpass.XXXXXXXXXX") || { umask "$audatty_saved_umask"; audatty_terminal_sudo "$@"; exit $?; }
trap 'rm -f -- "$audatty_dir/askpass" "$audatty_dir/unavailable"; rmdir -- "$audatty_dir"' 0
trap 'exit 1' HUP INT TERM
cat >"$audatty_dir/askpass" <<'AUDATTY_ASKPASS' || { umask "$audatty_saved_umask"; audatty_terminal_sudo "$@"; exit $?; }
@@SUDO_HELPER@@
AUDATTY_ASKPASS
chmod 700 "$audatty_dir/askpass" || { umask "$audatty_saved_umask"; audatty_terminal_sudo "$@"; exit $?; }
umask "$audatty_saved_umask"
SUDO_ASKPASS="$audatty_dir/askpass" command sudo -A "$@"
audatty_status=$?
if [ "$audatty_status" -ne 0 ] && [ -f "$audatty_dir/unavailable" ]; then
    audatty_terminal_sudo "$@"
    exit $?
fi
exit "$audatty_status"
