# Starting a safety net: arm ID KIND SECONDS ACCOUNT

# A refusal is recorded under the new ID, so that a later login can say why.
refuse() {
    mkdir -p "$base/$guard_id" && chmod 755 "$base/$guard_id"
    echo "audatty-guard;1;refused;$1;$kind;0;$(boot_now)" > "$base/$guard_id/status"
    chmod 644 "$base/$guard_id/status"
    echo "Audatty safety net not started: $2 ($1)" >&2
    exit 1
}

# True while another safety net still counts down or restores on this boot.
armed_elsewhere() {
    other=$(cat "$base/active" 2>/dev/null) || return 1
    [ -f "$base/$other/status" ] || return 1
    IFS=";" read -r tag version state why what until boot < "$base/$other/status"
    [ "$boot" = "$(boot_now)" ] || return 1
    case $state in
        armed) [ "$(uptime_now)" -lt $((until + 60)) ] ;;
        restoring) true ;;
        *) false ;;
    esac
}

# Keeps the last three finished folders. Only known names are removed from link,
# because another account can change what that folder holds.
remove_finished() {
    count=0
    for old in $(ls -1t "$base"); do
        case $old in *[!0-9a-f]*) continue ;; esac
        [ ${#old} -eq 32 ] || continue
        count=$((count + 1))
        [ $count -le 3 ] && continue
        done_dir=$base/$old
        rm -rf "$done_dir/run" "$done_dir/before" "$done_dir/rejected"
        rm -f "$done_dir/restore.sh" "$done_dir/status" "$done_dir/link/pending" "$done_dir/link/kept"
        rm -f "$done_dir/link/restore" "$done_dir/link/restoring"
        rmdir "$done_dir/link" "$done_dir" 2>/dev/null
    done
    return 0
}

start_runner() {
    if [ "$manager" = systemd ]; then
        collect=
        if systemd-run --help 2>/dev/null | grep -q -e --collect; then collect=--collect; fi
        systemd-run --quiet $collect --unit="audatty-guard-$guard_id" -p Restart=on-failure -p RestartSec=1 /bin/sh "$dir/run/guard.sh" run "$dir" 9>&-
    else
        setsid /bin/sh "$dir/run/guard.sh" run "$dir" < /dev/null > "$dir/run/runner.log" 2>&1 9>&- &
    fi
}

arm_guard() {
    guard_id=$1 kind=$2 seconds=$3 account=$4
    case $guard_id in *[!0-9a-f]* | "") exit 2 ;; esac
    [ ${#guard_id} -eq 32 ] || exit 2
    case $seconds in *[!0-9]* | "") exit 2 ;; esac
    if [ "$(id -u)" -ne 0 ]; then
        echo "Audatty safety net not started: root rights are needed" >&2
        exit 1
    fi
    mkdir -p "$base" && [ ! -L "$base" ] && chmod 755 "$base" || exit 1
    if present "$base/$guard_id"; then
        echo "Audatty safety net not started: this command was already used. Prepare a new one." >&2
        exit 1
    fi
    if command -v flock > /dev/null 2>&1; then
        exec 9> "$base/lock"
        flock -n 9 || refuse GUARD_ALREADY_ACTIVE "another safety net is being started"
    fi
    if armed_elsewhere; then refuse GUARD_ALREADY_ACTIVE "another safety net runs on this server"; fi
    if [ -d /run/systemd/system ] && command -v systemd-run > /dev/null 2>&1; then
        manager=systemd
    elif command -v rc-service > /dev/null 2>&1 && command -v setsid > /dev/null 2>&1; then
        manager=openrc
    else
        refuse GUARD_UNSUPPORTED "this server uses neither systemd nor OpenRC"
    fi
    id "$account" > /dev/null 2>&1 || refuse GUARD_UNSUPPORTED "the login account is unknown on this server"
    reason=GUARD_UNSUPPORTED
    message="this kind of change is not supported here"
    kind_check || refuse "$reason" "$message"
    remove_finished
    dir=$base/$guard_id
    mkdir "$dir" && chmod 755 "$dir" && mkdir "$dir/run" "$dir/before" "$dir/rejected" "$dir/link" || exit 1
    cp "$0" "$dir/run/guard.sh" || exit 1
    echo "$kind" > "$dir/run/kind"
    boot_now > "$dir/run/boot"
    echo $(($(uptime_now) + seconds)) > "$dir/run/end"
    kind_save || refuse GUARD_BASELINE_INVALID "the current state could not be saved"
    echo "exec sh $dir/run/guard.sh restore $dir" > "$dir/restore.sh"
    chmod 700 "$dir/restore.sh"
    : > "$dir/link/pending"
    chown "$account" "$dir/link" || refuse GUARD_UNSUPPORTED "the login account cannot own the confirmation folder"
    echo "$guard_id" > "$base/.active" && chmod 644 "$base/.active" && mv -f "$base/.active" "$base/active" || exit 1
    start_runner || refuse GUARD_UNSUPPORTED "the countdown could not be started"
    waited=0
    while [ ! -f "$dir/status" ] && [ $waited -lt 10 ]; do
        sleep 1
        waited=$((waited + 1))
    done
    if [ ! -f "$dir/status" ]; then
        # A runner that starts late must not restore anything, because the operator hears that it did not start.
        mv -T "$dir/link/pending" "$dir/link/kept" 2>/dev/null
        refuse GUARD_UNSUPPORTED "the countdown did not start"
    fi
    echo "Audatty safety net started. To restore by hand: sudo sh $dir/restore.sh"
    kind_notes
}

case $1 in
    arm) shift; arm_guard "$@" ;;
    run) dir=$2; run_guard ;;
    restore) dir=$2; restore_state && echo "Audatty safety net: the saved state is back" ;;
esac
