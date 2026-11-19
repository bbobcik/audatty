# The script is started explicitly in the chosen profile. Only the operator reads or writes its terminal.
set -eu
umask 077
export LC_ALL=C
sequence=0
item=0
count=0
effects=0
metadata_bytes=0
hex() { od -An -v -tx1 | tr -d ' \n'; }
text_field() { printf '%s' "$1" | hex; }
emit() {
    sequence=$((sequence + 1))
    message="8248;audatty-install;1;$run;1;$sequence;$item;$1"
    shift
    for field do message="$message;$field"; done
    [ "${#message}" -le 8192 ] || fail limit
    if [ -n "${TMUX:-}" ]; then
        printf '\033Ptmux;\033\033]%s\007\033\\' "$message" >&3
    else
        printf '\033]%s\007' "$message" >&3
    fi
}
fail() {
    reason=$1
    case $reason in
        target_changed) recovery='A reviewed target changed. Inspect a new selection.' ;;
        conflict) recovery='Two snippets have incompatible effects. Change the selection and inspect again.' ;;
        prerequisite) recovery='Check the required interpreter, tools and writable parent directories.' ;;
        invalid_report) recovery='Check the installer report contract and prepare the selection again.' ;;
        limit) recovery='The selection exceeds a review limit. Prepare a smaller selection.' ;;
        unsupported) recovery='This platform cannot preserve the required file properties. Review the target manually.' ;;
        unsafe_path) recovery='Select a regular file or explicitly select the resolved link target and inspect again.' ;;
        interrupted) recovery='Installation stopped. Inspect the target again to confirm its state.' ;;
        *) reason=io; recovery='Check the target and permissions, then inspect again.' ;;
    esac
    printf '\nAudatty: %s\n' "$recovery" >&3
    emit failure "$reason"
    exit 1
}
plain() {
    [ -n "$1" ] && [ "${#1}" -le 2048 ] || return 1
    case "$1" in *'
'*) return 1 ;; esac
    if printf '%s' "$1" | grep -q '[[:cntrl:]]'; then return 1; fi
}
effect() {
    plain "$3" && plain "$4" || fail invalid_report
    effects=$((effects + 1))
    metadata_bytes=$((metadata_bytes + ${#3} + ${#4}))
    [ "$effects" -le 256 ] && [ "$metadata_bytes" -le 1048576 ] || fail limit
    emit effect "$1" "$2" "$(text_field "$3")" "$(text_field "$4")"
    printf '  %s  %s — %s\n' "$2" "$3" "$4" >&3
}
add_item() {
    count=$((count + 1))
    d=$work/$count
    mkdir "$d" "$d/effects"
    printf '%s' "$1" >"$d/shell"
    printf '%s' "$2" >"$d/name"
    printf '%s' "$3" >"$d/kind"
    printf '%s' "$4" >"$d/path"
    printf '%s' "$5" >"$d/body"
    printf '%s' "${6:-false}" >"$d/trusted"
}
reserve_snapshot() {
    snapshot_size=$(stat -c %s -- "$1") || fail unsupported
    retained_size=$(du -sb "$work" | awk '{print $1}') || fail unsupported
    [ "$snapshot_size" -le 16777216 ] && [ "$((retained_size + snapshot_size * 4))" -le 67108864 ] || fail limit
}
install_report_helper() {
    cat >"$work/bin/audatty-install-report" <<'AUDATTY_REPORT'
#!/bin/sh
set -eu
umask 077
bad() { : >"$AUDATTY_INSTALL_WORK/report-error"; exit 1; }
[ "${1:-}" != --audatty-probe ] || exit 0
case $1 in
    effect)
        [ "$#" = 5 ] && [ "$AUDATTY_INSTALL_PHASE" = inspect ] || bad
        case $2 in ''|[!a-z]*|*[!a-z0-9_-]*) bad ;; esac
        [ "${#2}" -le 64 ] || bad
        case $3 in create|replace|current|mkdir|blocked|link) ;; *) bad ;; esac
        dir=$AUDATTY_INSTALL_WORK/effects/$2
        mkdir "$dir" || bad
        printf '%s' "$3" >"$dir/action"
        printf '%s' "$4" >"$dir/path"
        printf '%s' "$5" >"$dir/summary"
        printf '%s\n' "$2" >>"$AUDATTY_INSTALL_WORK/order" ;;
    result)
        [ "$#" = 3 ] && [ "$AUDATTY_INSTALL_PHASE" = apply ] || bad
        case $2 in ''|*[!a-z0-9_-]*) bad ;; esac
        case $3 in installed|current|skipped) ;; *) bad ;; esac
        dir=$AUDATTY_INSTALL_WORK/effects/$2
        [ -d "$dir" ] && (set -C; printf '%s' "$3" >"$dir/result") || bad ;;
    failure)
        [ "$#" = 2 ] || bad
        case $2 in target_changed|conflict|prerequisite|invalid_report|io|limit|unsupported|unsafe_path) ;; *) bad ;; esac
        printf '%s' "$2" >"$AUDATTY_INSTALL_WORK/failure" ;;
    *) bad ;;
esac
AUDATTY_REPORT
    chmod 700 "$work/bin/audatty-install-report"
}
run_child() {
    interpreter=$(cat "$d/shell")
    [ "$interpreter" != generic ] || interpreter=sh
    [ "$(cat "$d/trusted")" = true ] || command -v "$interpreter" >/dev/null || fail prerequisite
    export AUDATTY_INSTALL_WORK="$d" AUDATTY_INSTALL_PHASE="$1" AUDATTY_INSTALL_PROTOCOL=1
    export AUDATTY_INSTALL_RUN="$run" AUDATTY_INSTALL_REVISION=1 AUDATTY_INSTALL_ITEM="$item"
    export AUDATTY_REPORT_HELPER="$work/bin/audatty-install-report" AUDATTY_PRESET_HELPER="$work/bin/audatty-install-preset"
    child_body="$d/body"
    if [ "$(cat "$d/trusted")" = true ]; then
        # Only bundled adapters use this private interpreter entry point. Custom v1 stays executable-on-PATH.
        sed 's/audatty-install-preset/sh "$AUDATTY_PRESET_HELPER"/g' "$d/body" >"$d/prepared-body"
        child_body="$d/prepared-body"
    else
        "$AUDATTY_REPORT_HELPER" --audatty-probe >/dev/null 2>&1 || fail prerequisite
    fi
    child_ok=true
    if [ "$(cat "$d/trusted")" = true ]; then
        if grep -q '^# Audatty interactive body$' "$d/body"; then
            sh "$AUDATTY_PRESET_HELPER" startup </dev/null >/dev/null 2>&1 3>&- || child_ok=false
        elif [ "$interpreter" = fish ]; then
            env -u BASH_ENV -u ENV fish --no-config "$child_body" "$1" </dev/null >/dev/null 2>&1 3>&- || child_ok=false
        else
            # Remaining Bash/Zsh/Generic bundled adapters have POSIX entry points.
            env -u BASH_ENV -u ENV -u SHELLOPTS -u BASHOPTS sh "$child_body" "$1" </dev/null >/dev/null 2>&1 3>&- || child_ok=false
        fi
    else
        "$interpreter" "$child_body" "$1" </dev/null >/dev/null 2>&1 3>&- || child_ok=false
    fi
    child_error=
    if [ -f "$d/report-error" ]; then child_error=invalid_report
    elif [ -f "$d/failure" ]; then child_error=$(cat "$d/failure")
    elif ! "$child_ok"; then child_error=io
    elif [ ! -s "$d/order" ] && [ ! -d "$d/preset" ]; then child_error=invalid_report; fi
    if [ -n "$child_error" ] && { [ "$1" = inspect ] || [ -d "$d/preset" ]; }; then fail "$child_error"; fi
}
