# Audatty lockout safety net, shared part. These scripts travel inside a quoted shell
# command, so they contain no single quote, no backslash and no tab character.
PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
export PATH
LC_ALL=C
export LC_ALL
umask 077
base=/var/lib/audatty-guard

uptime_now() { cut -d. -f1 /proc/uptime; }
boot_now() { cat /proc/sys/kernel/random/boot_id; }
present() { [ -L "$1" ] || [ -e "$1" ]; }

# status STATE REASON: only root writes this file, and it replaces the file in one step.
status() {
    echo "audatty-guard;1;$1;$2;$(cat "$dir/run/kind");$(cat "$dir/run/end");$(cat "$dir/run/boot")" > "$dir/.status" &&
        chmod 644 "$dir/.status" && mv -f "$dir/.status" "$dir/status"
}

# The changed files are kept once, so that a repeated restore does not replace them.
restore_state() {
    if [ ! -e "$dir/rejected/complete" ]; then
        kind_reject
        : > "$dir/rejected/complete"
    fi
    kind_restore || return 1
    # A service that is started here must not inherit the narrow umask of this script.
    umask 022
    kind_load
    loaded=$?
    umask 077
    return $loaded
}
