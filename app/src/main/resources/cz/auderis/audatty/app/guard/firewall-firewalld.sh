# Protects the firewalld configuration and whether firewalld runs.
fw_conf=/etc/firewalld

fw_running() {
    firewall-cmd --state > /dev/null 2>&1 && echo yes
}

fw_boot_start() {
    systemctl is-enabled --quiet firewalld.service 2> /dev/null && echo yes
}

# One line for each setting, so that the runtime and permanent rules compare in any order.
# Interfaces are left out, because the network service assigns them while the server runs.
fw_flatten() {
    set -f
    name=
    while IFS= read -r line; do
        case $line in
            "") continue ;;
            [[:space:]]*) ;;
            *) name=${line%% *}; continue ;;
        esac
        key=
        for word in $line; do
            if [ -z "$key" ]; then
                case $word in
                    interfaces:) break ;;
                    *:) key=$word; continue ;;
                    *) echo "$name $line"; break ;;
                esac
            fi
            echo "$name $key $word"
        done
    done
    set +f
}

# fw_rules reads the runtime rules, and fw_rules --permanent reads the saved ones.
fw_rules() {
    {
        firewall-cmd "$@" --list-all-zones
        firewall-cmd "$@" --list-all-policies 2> /dev/null
    } | fw_flatten | sort
    {
        firewall-cmd "$@" --direct --get-all-chains
        firewall-cmd "$@" --direct --get-all-rules
        firewall-cmd "$@" --direct --get-all-passthroughs
    } 2> /dev/null | sort
}

kind_check() {
    if ! command -v firewall-cmd > /dev/null 2>&1; then message="firewalld was not found"; return 1; fi
    if [ ! -d /run/systemd/system ]; then message="firewalld is covered on systemd servers only"; return 1; fi
    if [ -L "$fw_conf" ] || [ -n "$(find "$fw_conf" -type l 2> /dev/null)" ]; then
        message="$fw_conf holds a symbolic link"
        return 1
    fi
    if ! firewall-offline-cmd --check-config > /dev/null 2>&1; then
        reason=GUARD_BASELINE_INVALID
        message="the current firewalld configuration is not valid, so a restore would not help"
        return 1
    fi
    # A restore would drop a runtime rule, and that rule may be what allows SSH.
    if [ "$(fw_running)" = yes ] && [ "$(fw_rules)" != "$(fw_rules --permanent)" ]; then
        reason=GUARD_RULES_NOT_PERMANENT
        message="firewalld has runtime rules that are not permanent. Keep them with firewall-cmd --runtime-to-permanent, or drop them with firewall-cmd --reload"
        return 1
    fi
}

kind_save() {
    fw_running > "$dir/run/active"
    fw_boot_start > "$dir/run/boot-start"
    cp -a "$fw_conf" "$dir/before/firewalld"
}

kind_reject() {
    cp -a "$fw_conf" "$dir/rejected/firewalld"
    if [ "$(fw_running)" = yes ]; then fw_rules > "$dir/rejected/runtime"; fi
}

kind_restore() {
    rm -rf "$fw_conf.audatty"
    cp -a "$dir/before/firewalld" "$fw_conf.audatty" && rm -rf "$fw_conf" && mv "$fw_conf.audatty" "$fw_conf"
}

fw_restore_boot_start() {
    before=$(cat "$dir/run/boot-start")
    if [ "$before" = "$(fw_boot_start)" ]; then return 0; fi
    if [ "$before" = yes ]; then systemctl enable firewalld.service; else systemctl disable firewalld.service; fi
}

kind_load() {
    fw_restore_boot_start
    if [ "$(cat "$dir/run/active")" != yes ]; then
        systemctl stop firewalld.service
        return
    fi
    if [ "$(fw_running)" != yes ]; then
        systemctl start firewalld.service
        return
    fi
    firewall-cmd --complete-reload || return 1
    if firewall-cmd --query-panic > /dev/null 2>&1; then firewall-cmd --panic-off; fi
}

kind_notes() {
    echo "Audatty safety net: not protected, rules that other programs add to the firewall"
}
