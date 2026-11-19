set -eu
umask 077
export LC_ALL=C
for tool in flock sha256sum base64 stat timeout; do command -v "$tool" >/dev/null || { printf 'Audatty: required installer tool is unavailable. Use the saved script.\n' >&2; exit 1; }; done
root=${TMPDIR:-/tmp}/.audatty-install-$(id -u)
if [ ! -e "$root" ]; then mkdir -m 700 -- "$root" || exit 1; fi
[ ! -L "$root" ] && [ -d "$root" ] && [ "$(stat -c '%u:%a' -- "$root")" = "$(id -u):700" ] || exit 1
exec 8>"$root/.registry-lock"
flock -w 10 8 || exit 1
stage=$root/$run-$revision
now=$(date +%s)
managed_stage() {
    managed=$1; managed_name=${managed##*/}
    printf '%s' "$managed_name" | grep -Eq '^[0-9a-f]{32}-[1-9][0-9]{0,8}$' || return 1
    [ ! -L "$managed" ] && [ -d "$managed" ] && [ "$(stat -c '%u:%a' -- "$managed")" = "$(id -u):700" ] || return 1
    for managed_file in identity live; do
        [ ! -L "$managed/$managed_file" ] && [ -f "$managed/$managed_file" ] \
            && [ "$(stat -c '%u:%a' -- "$managed/$managed_file")" = "$(id -u):600" ] || return 1
    done
    [ "$(cat "$managed/identity")" = "audatty-stage;2;$managed_name" ] || return 1
    for managed_entry in "$managed"/* "$managed"/.[!.]*; do
        [ -e "$managed_entry" ] || [ -L "$managed_entry" ] || continue
        [ ! -L "$managed_entry" ] || return 1
        case ${managed_entry##*/} in identity|live|deadline|runner|state|manifest|state-paths|chunks|work|claimed|.runner.*|.manifest.*|.work.*) ;; *) return 1 ;; esac
    done
}
if [ "$phase" = inspect ]; then
    count=0
    for old in "$root"/*; do
        [ -e "$old" ] || continue
        managed_stage "$old" || continue
        expires=$(cat "$old/deadline" 2>/dev/null || printf '0')
        case $expires in ''|0|*[!0-9]*) expires=$(stat -c %Y -- "$old/identity"); expires=$((expires + 600)) ;; esac
        if [ "$expires" -gt 0 ] && [ "$expires" -le "$now" ]; then
            (exec 7<>"$old/live"; flock -n 7 && managed_stage "$old" && rm -rf -- "$old") || :
        fi
        if [ -d "$old" ]; then count=$((count + 1)); fi
    done
    [ "$count" -lt 4 ] || { printf 'Audatty: pending installer plans need cleanup. Close completed wizards and retry after expiry.\n' >&2; exit 1; }
    mkdir -m 700 -- "$stage" || exit 1
    : >"$stage/live"
    printf '%s' "audatty-stage;2;$run-$revision" >"$stage/identity"
    printf '%s' "$((now + 600))" >"$stage/deadline"
    printf '%s' "$payload" | base64 -d >"$stage/runner" || exit 1
fi
managed_stage "$stage" || exit 1
exec 9<>"$stage/live"
flock -n 9 || exit 1
flock -u 8
[ ! -L "$stage/runner" ] && [ -f "$stage/runner" ] || exit 1
pin=$(mktemp "$stage/.runner.XXXXXXXX") || exit 1
cleanup_launcher() {
    rm -f -- "$pin"
    if { [ "$phase" = apply ] || [ ! -f "$stage/state" ]; } && managed_stage "$stage"; then rm -rf -- "$stage"; fi
}
trap cleanup_launcher 0
cp -- "$stage/runner" "$pin"
[ "$(sha256sum "$pin" | awk '{print $1}')" = "$runner_digest" ] || exit 1
export AUDATTY_STAGE="$stage"
result=0
if [ "$phase" = inspect ]; then timeout -k 5 600 sh "$pin" "$phase" "$approved" || result=$?
else sh "$pin" "$phase" "$approved" || result=$?; fi
exit "$result"
