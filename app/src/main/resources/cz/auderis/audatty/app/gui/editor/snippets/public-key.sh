(
    umask 077
    # Audatty public-key install contract v1
    public_key=@@PUBLIC_KEY@@
    if [ "${AUDATTY_INSTALL_PROTOCOL:-}" = 1 ] && [ "${1:-}" = "${AUDATTY_INSTALL_PHASE:-}" ]; then
        case ${1:-} in inspect|apply) exec audatty-install-preset public-key "$public_key" ;; esac
    fi
    ssh_dir=${HOME:?HOME is unset}/.ssh
    keys=$ssh_dir/authorized_keys
    if [ -L "$ssh_dir" ] || [ -L "$keys" ]; then
        printf '%s\n' 'Choose the approved enrollment process for a symlinked SSH path.' >&2
        exit 1
    fi
    mkdir -p "$ssh_dir" && chmod 700 "$ssh_dir" || exit 1
    if [ -e "$keys" ]; then
        [ -f "$keys" ] && chmod 600 "$keys" || exit 1
        key_kind=${public_key%% *}
        key_data=${public_key#* }
        existing=$(awk -v kind="$key_kind" -v data="$key_data" '
            /^[[:space:]]*#/ { next }
            { for (i = 1; i < NF; i++) if ($i == kind && $(i+1) == data) found = 1 }
            END { if (found) print "present" }
        ' "$keys") || exit 1
        if [ "$existing" = present ]; then
            printf '%s\n' 'This public key is already installed.'
            exit 0
        fi
        printf '\n%s\n' "$public_key" >>"$keys" || exit 1
    else
        (set -C; printf '%s\n' "$public_key" >"$keys") || exit 1
    fi
    printf '%s\n' 'Public key added to authorized_keys.'
)
