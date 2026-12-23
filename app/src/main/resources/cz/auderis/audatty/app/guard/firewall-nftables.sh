# Protects the nftables ruleset and its configuration files.
nft_paths="/etc/nftables.conf /etc/nftables.nft /etc/nftables.d /etc/nftables /etc/sysconfig/nftables.conf"

# The whole ruleset as one transaction that replaces whatever is loaded.
nft_dump() {
    echo "flush ruleset"
    nft list ruleset
}

nft_legacy_rules() {
    cat /proc/net/ip_tables_names /proc/net/ip6_tables_names 2> /dev/null | grep -q .
}

# nft_copy PATH FOLDER keeps the full path below the folder.
nft_copy() {
    if [ ! -e "$1" ]; then return 0; fi
    mkdir -p "$2$(dirname "$1")" && cp -a "$1" "$2$1"
}

nft_boot_start() {
    if [ -d /run/systemd/system ]; then
        systemctl is-enabled --quiet nftables.service 2> /dev/null && echo yes
    else
        rc-update show default 2> /dev/null | grep -qw nftables && echo yes
    fi
}

kind_check() {
    if ! command -v nft > /dev/null 2>&1; then message="nft was not found"; return 1; fi
    if ! rules=$(nft list ruleset 2> /dev/null); then message="the ruleset cannot be read"; return 1; fi
    if [ -z "$rules" ] && nft_legacy_rules; then
        message="only the older iptables tools manage the rules"
        return 1
    fi
    trial=$(mktemp) || return 1
    nft_dump > "$trial"
    # Rules that iptables extensions made are listed in a form that nft cannot read.
    if grep -qE "(^| )xt (match|target)|# xt_" "$trial" || ! nft -c -f "$trial" > /dev/null 2>&1; then
        rm -f "$trial"
        reason=GUARD_BASELINE_INVALID
        message="the current ruleset cannot be loaded again, for example because of iptables extensions"
        return 1
    fi
    rm -f "$trial"
    for path in $nft_paths; do
        if [ -L "$path" ]; then message="$path is a symbolic link"; return 1; fi
    done
}

kind_save() {
    nft_dump > "$dir/before/ruleset.nft" && nft -c -f "$dir/before/ruleset.nft" || return 1
    nft_boot_start > "$dir/run/boot-start"
    for path in $nft_paths; do nft_copy "$path" "$dir/before" || return 1; done
}

kind_reject() {
    nft_dump > "$dir/rejected/ruleset.nft"
    for path in $nft_paths; do nft_copy "$path" "$dir/rejected"; done
}

kind_restore() {
    for path in $nft_paths; do
        if [ -e "$dir/before$path" ]; then
            rm -rf "$path.audatty"
            cp -a "$dir/before$path" "$path.audatty" && rm -rf "$path" && mv "$path.audatty" "$path" || return 1
        else
            rm -rf "$path"
        fi
    done
}

# One transaction, so the server is never without rules. The service is left as it runs,
# because stopping it would remove every rule first.
kind_load() {
    if [ "$(cat "$dir/run/boot-start")" != yes ] && [ "$(nft_boot_start)" = yes ]; then
        if [ -d /run/systemd/system ]; then
            systemctl disable nftables.service 2> /dev/null
        else
            rc-update del nftables default
        fi
    fi
    nft -f "$dir/before/ruleset.nft"
}

kind_notes() {
    rules=$(nft list ruleset 2> /dev/null)
    for pair in DOCKER:Docker f2b:fail2ban KUBE-:Kubernetes; do
        if printf "%s" "$rules" | grep -q -e "${pair%%:*}"; then
            echo "Audatty safety net: a restore also removes rules that ${pair#*:} adds from now on"
        fi
    done
    if nft_legacy_rules; then echo "Audatty safety net: not protected, rules of the older iptables tools"; fi
}
