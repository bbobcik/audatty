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
if [ "$phase" = inspect ]; then
    count=0
    for old in "$root"/*; do
        [ -e "$old" ] || continue
        [ ! -L "$old" ] && [ -d "$old" ] && [ "$(stat -c '%u:%a' -- "$old")" = "$(id -u):700" ] || exit 1
        expires=$(cat "$old/deadline" 2>/dev/null || printf '0')
        case $expires in ''|*[!0-9]*) expires=0 ;; esac
        if [ "$expires" -gt 0 ] && [ "$expires" -le "$now" ]; then
            (exec 7>"$old/live"; flock -n 7 && rm -rf -- "$old") || :
        fi
        if [ -d "$old" ]; then count=$((count + 1)); fi
    done
    [ "$count" -lt 4 ] || { printf 'Audatty: pending installer plans need cleanup. Close completed wizards and retry after expiry.\n' >&2; exit 1; }
    mkdir -m 700 -- "$stage" || exit 1
    printf '%s' "$((now + 600))" >"$stage/deadline"
    printf '%s' "$payload" | base64 -d >"$stage/runner" || exit 1
fi
[ ! -L "$stage" ] && [ -d "$stage" ] && [ "$(stat -c '%u:%a' -- "$stage")" = "$(id -u):700" ] || exit 1
exec 9>"$stage/live"
flock -n 9 || exit 1
flock -u 8
[ ! -L "$stage/runner" ] && [ -f "$stage/runner" ] || exit 1
pin=$(mktemp "$stage/.runner.XXXXXXXX") || exit 1
cleanup_launcher() {
    rm -f -- "$pin"
    if [ "$phase" = apply ] || [ ! -f "$stage/state" ]; then rm -rf -- "$stage"; fi
}
trap cleanup_launcher 0
cp -- "$stage/runner" "$pin"
[ "$(sha256sum "$pin" | awk '{print $1}')" = "$runner_digest" ] || exit 1
export AUDATTY_STAGE="$stage"
result=0
if [ "$phase" = inspect ]; then timeout -k 5 600 sh "$pin" "$phase" "$approved" || result=$?
else sh "$pin" "$phase" "$approved" || result=$?; fi
exit "$result"
