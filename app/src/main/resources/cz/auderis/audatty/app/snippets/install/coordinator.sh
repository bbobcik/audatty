exec 3<>/dev/tty || exit 1
case ${HOME:-} in /*) ;; *) fail unsafe_path ;; esac
account=$(id -un) && host=$(uname -n) || fail prerequisite
detected=$(ps -p "$PPID" -o comm= 2>/dev/null | awk '{print $1}')
detected=${detected##*/}; detected=${detected#-}
case "$detected" in bash|zsh|fish) ;; *) detected=unknown ;; esac
plain "$account" && plain "$host" && plain "$HOME" || fail unsafe_path
work=$(mktemp -d) || fail io
pub=
cleanup() {
    if [ -n "$pub" ]; then rm -f -- "$pub/next"; rmdir -- "$pub"; fi
    rm -rf -- "$work"
}
trap cleanup 0
trap 'fail interrupted' HUP INT TERM
mkdir "$work/bin" "$work/targets" "$work/created"
: >"$work/claims"
# Verify publication semantics in private scratch space before asking to change a target.
(
    cd "$work" &&
    printf 'first' >probe-a &&
    cp --preserve=all -- probe-a probe-b &&
    stat -Lc '%d:%i' -- probe-b >/dev/null &&
    printf 'second' >probe-b &&
    { mv -nT -- probe-a probe-b || :; } && [ -f probe-a ] && [ "$(cat probe-b)" = second ] &&
    mv -nT -- probe-a probe-new && [ -f probe-new ] && [ ! -e probe-a ] &&
    mv -- probe-new probe-a &&
    cp --attributes-only --preserve=all -- probe-b probe-a &&
    mv -fT -- probe-a probe-b && [ ! -e probe-a ]
) >/dev/null 2>&1 || fail unsupported
pack_items
install_report_helper
write_preset_helper
PATH="$work/bin:$PATH"; export PATH
emit ready "$(text_field "$account")" "$(text_field "$host")" "$(text_field "$HOME")" "$(text_field "$detected")"
printf '\nAudatty installation for %s@%s\nHome: %s\n' "$account" "$host" "$HOME" >&3
for phase in inspect apply; do
    item=1
    while [ "$item" -le "$count" ]; do
        d=$work/$item
        name=$(cat "$d/name")
        kind=$(cat "$d/kind")
        printf '\n%s / %s\n' "$(cat "$d/shell")" "$name" >&3
        if [ "$kind" = file ]; then
            if [ "$phase" = inspect ]; then inspect_file; else publish_file; fi
        else
            run_child "$phase"
            if [ -d "$d/preset" ]; then
                if [ "$phase" = inspect ]; then collect_preset
                else publish_preset_target; fi
                item=$((item + 1)); continue
            fi
            outcome=current
            any_installed=false; any_skipped=false
            while IFS= read -r id; do
                entry="$d/effects/$id"
                if [ "$phase" = inspect ]; then
                    path=$(cat "$entry/path")
                    case $path in /*) ;; *) fail invalid_report ;; esac
                    action=$(cat "$entry/action")
                    claim "$path" "$action"
                    effect "$id" "$action" "$path" "$(cat "$entry/summary")"
                    case $action in blocked|link) fail unsafe_path ;; esac
                else
                    if [ ! -f "$entry/result" ]; then child_error=${child_error:-invalid_report}; continue; fi
                    result=$(cat "$entry/result")
                    emit effect-result "$id" "$result"
                    case "$result" in installed) any_installed=true ;; skipped) any_skipped=true ;; esac
                fi
            done <"$d/order"
            if [ -n "$child_error" ]; then fail "$child_error"; fi
            if "$any_installed" && "$any_skipped"; then outcome=partial
            elif "$any_installed"; then outcome=installed
            elif "$any_skipped"; then outcome=skipped; fi
        fi
        if [ "$phase" = apply ]; then emit result "$outcome"; printf '  %s\n' "$outcome" >&3; fi
        item=$((item + 1))
    done
    item=0
    if [ "$phase" = inspect ]; then
        prepare_preset_targets
        item=0
        emit inspected
        approval="apply $(printf '%.8s' "$run")"
        printf '\nReview these changes. Type "%s" here to apply, or press Enter to cancel: ' "$approval" >&3
        if ! IFS= read -r answer <&3 || [ "$answer" != "$approval" ]; then
            emit cancelled
            printf 'Cancelled.\n' >&3
            exit 0
        fi
        emit applying
    fi
done
emit end
printf '\nInstallation complete. Start the applicable shell or application to activate its settings.\n' >&3
