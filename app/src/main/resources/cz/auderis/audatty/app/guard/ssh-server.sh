# Protects the SSH server configuration.
ssh_conf=/etc/ssh/sshd_config
ssh_confd=/etc/ssh/sshd_config.d

ssh_find_service() {
    ssh_unit=
    ssh_socket=
    if [ -d /run/systemd/system ]; then
        for name in ssh sshd; do
            if systemctl is-active --quiet "$name.socket"; then
                ssh_socket=$name.socket
                ssh_unit=$name.service
                break
            fi
        done
        if [ -z "$ssh_socket" ]; then
            for name in ssh sshd; do
                if systemctl is-active --quiet "$name.service"; then ssh_unit=$name.service; break; fi
            done
        fi
    else
        for name in sshd ssh; do
            if rc-service "$name" status > /dev/null 2>&1; then ssh_unit=$name; break; fi
        done
    fi
    [ -n "$ssh_unit" ]
}

ssh_config_valid() {
    mkdir -p /run/sshd && chmod 755 /run/sshd
    sshd -t
}

kind_check() {
    if ! command -v sshd > /dev/null 2>&1; then message="sshd was not found"; return 1; fi
    if ! ssh_config_valid > /dev/null 2>&1; then
        reason=GUARD_BASELINE_INVALID
        message="sshd -t already fails, so a restore would not help"
        return 1
    fi
    if ! ssh_find_service; then message="no running SSH service or socket was found"; return 1; fi
    # A restore of a link would not restore the file behind it.
    for path in "$ssh_conf" "$ssh_confd" "$ssh_confd"/* "$ssh_confd"/.[!.]*; do
        if [ -L "$path" ]; then message="$path is a symbolic link"; return 1; fi
    done
}

kind_save() {
    echo "$ssh_unit" > "$dir/run/unit"
    echo "$ssh_socket" > "$dir/run/socket"
    if [ -e "$ssh_conf" ]; then cp -a "$ssh_conf" "$dir/before/sshd_config" || return 1; fi
    if [ -d "$ssh_confd" ]; then cp -a "$ssh_confd" "$dir/before/sshd_config.d" || return 1; fi
}

kind_reject() {
    if [ -e "$ssh_conf" ]; then cp -a "$ssh_conf" "$dir/rejected/sshd_config"; fi
    if [ -d "$ssh_confd" ]; then cp -a "$ssh_confd" "$dir/rejected/sshd_config.d"; fi
}

kind_restore() {
    if [ -e "$dir/before/sshd_config" ]; then
        rm -f "$ssh_conf.audatty"
        cp -a "$dir/before/sshd_config" "$ssh_conf.audatty" && mv -f "$ssh_conf.audatty" "$ssh_conf" || return 1
    else
        rm -f "$ssh_conf"
    fi
    if [ -d "$dir/before/sshd_config.d" ]; then
        if [ -L "$ssh_confd" ] || { [ -e "$ssh_confd" ] && [ ! -d "$ssh_confd" ]; }; then rm -f "$ssh_confd"; fi
        mkdir -p "$ssh_confd" && find "$ssh_confd" -mindepth 1 -delete &&
            cp -a "$dir/before/sshd_config.d/." "$ssh_confd/"
    else
        rm -rf "$ssh_confd"
    fi
}

# A restart, not a reload, because the change may have stopped the service.
kind_load() {
    ssh_config_valid || return 1
    unit=$(cat "$dir/run/unit")
    socket=$(cat "$dir/run/socket")
    if [ -d /run/systemd/system ]; then
        systemctl daemon-reload
        if [ -n "$socket" ]; then
            # The socket holds the port, and it cannot restart while the service uses it.
            systemctl stop "$unit" 2> /dev/null
            systemctl reset-failed "$unit" "$socket" 2> /dev/null
            systemctl restart "$socket" && systemctl is-active --quiet "$socket"
        else
            systemctl reset-failed "$unit" 2> /dev/null
            systemctl restart "$unit" && systemctl is-active --quiet "$unit"
        fi
    else
        rc-service "$unit" restart || { rc-service "$unit" zap && rc-service "$unit" start; }
    fi
}

# Names included files that a restore does not cover.
kind_notes() {
    grep -ihE "^[[:space:]]*include[[:space:]]" "$ssh_conf" "$ssh_confd"/* 2> /dev/null | {
        set -f
        while read -r word targets; do
            for target in $targets; do
                case $target in /*) ;; *) target=/etc/ssh/$target ;; esac
                case $target in
                    "$ssh_confd"/*) ;;
                    *) echo "Audatty safety net: not protected, included from $target" ;;
                esac
            done
        done
    }
    if [ -n "$ssh_socket" ]; then
        echo "Audatty safety net: not protected, systemd drop-in files of $ssh_socket"
    fi
}
