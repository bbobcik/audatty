# Protects the ufw configuration and whether ufw is active.
ufw_paths="/etc/ufw /etc/default/ufw /var/lib/ufw /lib/ufw/user.rules /lib/ufw/user6.rules"

ufw_active() {
    ufw status 2> /dev/null | grep -q "^Status: active" && echo yes
}

# ufw_copy PATH FOLDER keeps the full path below the folder.
ufw_copy() {
    if [ ! -e "$1" ]; then return 0; fi
    mkdir -p "$2$(dirname "$1")" && cp -a "$1" "$2$1"
}

# The rule files are loaded by iptables-restore, which can test them without loading anything.
ufw_rules_valid() {
    for file in /etc/ufw/before.rules /etc/ufw/after.rules /etc/ufw/user.rules; do
        if [ -f "$file" ]; then iptables-restore --test --noflush < "$file" || return 1; fi
    done
    if grep -qi "^IPV6=yes" /etc/default/ufw; then
        for file in /etc/ufw/before6.rules /etc/ufw/after6.rules /etc/ufw/user6.rules; do
            if [ -f "$file" ]; then ip6tables-restore --test --noflush < "$file" || return 1; fi
        done
    fi
}

# The test mode accepts a jump to a chain that does not exist. While ufw is active,
# every chain that a rule names is either loaded now or declared in the rule files.
ufw_chains_valid() {
    if [ "$(ufw_active)" != yes ]; then return 0; fi
    known=$(
        { iptables -S; ip6tables -S; } 2> /dev/null | grep "^-N " | cut -d" " -f2
        cat /etc/ufw/*.rules | grep "^:" | cut -c2- | cut -d" " -f1
    )
    named=$(
        grep -hoE "^-[AI] ufw6?-[A-Za-z0-9-]+" /etc/ufw/*.rules | cut -d" " -f2
        grep -hoE " -[jg] ufw6?-[A-Za-z0-9-]+" /etc/ufw/*.rules | cut -d" " -f3
    )
    for target in $named; do
        printf "%s" "$known" | grep -qx -e "$target" || return 1
    done
}

kind_check() {
    if ! command -v ufw > /dev/null 2>&1; then message="ufw was not found"; return 1; fi
    if ! ufw status > /dev/null 2>&1; then message="the state of ufw cannot be read"; return 1; fi
    if ! ufw_rules_valid > /dev/null 2>&1 || ! ufw_chains_valid; then
        reason=GUARD_BASELINE_INVALID
        message="the current ufw rule files cannot be loaded, so a restore would not help"
        return 1
    fi
    for path in $ufw_paths; do
        if [ -L "$path" ]; then message="$path is a symbolic link"; return 1; fi
    done
}

kind_save() {
    ufw_active > "$dir/run/active"
    for path in $ufw_paths; do ufw_copy "$path" "$dir/before" || return 1; done
}

kind_reject() {
    ufw_active > "$dir/rejected/active"
    for path in $ufw_paths; do ufw_copy "$path" "$dir/rejected"; done
}

kind_restore() {
    for path in $ufw_paths; do
        if [ -e "$dir/before$path" ]; then
            rm -rf "$path.audatty"
            cp -a "$dir/before$path" "$path.audatty" && rm -rf "$path" && mv "$path.audatty" "$path" || return 1
        else
            rm -rf "$path"
        fi
    done
}

kind_load() {
    if [ "$(cat "$dir/run/active")" = yes ]; then
        ufw --force enable && ufw reload
    else
        ufw disable
    fi
}

kind_notes() {
    echo "Audatty safety net: not protected, rules that other programs add to the firewall"
}
