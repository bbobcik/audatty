# The countdown. It runs as root in a folder that the login account controls in part,
# so it reads no content from link, follows no link there and renames with mv -T.

# Without systemd the runner stays in the control group of the service that started it,
# and a restart of that service could end the runner in the middle of a restore.
leave_service_group() {
    if [ -d /run/systemd/system ]; then return 0; fi
    for group in /sys/fs/cgroup/cgroup.procs /sys/fs/cgroup/*/cgroup.procs; do
        if [ -w "$group" ]; then { echo $$ > "$group"; } 2>/dev/null; fi
    done
    return 0
}

finish() {
    status restoring -
    if restore_state >> "$dir/run/restore.log" 2>&1; then
        status restored -
    else
        status failed GUARD_RESTORE_FAILED
    fi
    exit 0
}

run_guard() {
    cd /
    leave_service_group
    link=$dir/link
    if [ "$(boot_now)" != "$(cat "$dir/run/boot")" ]; then exit 0; fi
    end=$(cat "$dir/run/end")
    if present "$link/restoring"; then finish; fi
    status armed -
    while :; do
        if present "$link/kept"; then status kept -; exit 0; fi
        if present "$link/restoring"; then finish; fi
        if present "$link/restore"; then
            if mv -T "$link/restore" "$link/restoring" 2>/dev/null; then finish; fi
        fi
        if [ "$(uptime_now)" -ge "$end" ]; then
            if mv -T "$link/pending" "$link/restoring" 2>/dev/null; then finish; fi
            # Nobody kept the change, so restore even if the link folder is not as expected.
            if ! present "$link/kept"; then finish; fi
        fi
        sleep 1
    done
}
