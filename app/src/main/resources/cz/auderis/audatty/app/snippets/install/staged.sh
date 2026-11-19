# Overrides the v1 terminal framing while retaining the child installer API.
phase=${1:-inspect}
approved=${2:-}
stage=$AUDATTY_STAGE
work=$stage/work
pub=
exec 3<>/dev/tty || exit 1
sequence=0
item=0
emit() {
    if [ "$1" = result ] && [ "${defer_results:-false}" = true ]; then return; fi
    sequence=$((sequence + 1))
    [ "$sequence" -le 2048 ] || exit 1
    message="8248;audatty-install;2;$run;$revision;$phase;$sequence;$item;$1"
    shift
    for field do message="$message;$field"; done
    [ "${#message}" -le 8192 ] || exit 1
    if [ -n "${TMUX:-}" ]; then
        printf '\033Ptmux;\033\033]%s\007\033\\' "$message" >&3
    else printf '\033]%s\007' "$message" >&3; fi
}
effect() {
    plain "$3" && plain "$4" || fail invalid_report
    effects=$((effects + 1))
    metadata_bytes=$((metadata_bytes + ${#3} + ${#4}))
    [ "$effects" -le 256 ] && [ "$metadata_bytes" -le 1048576 ] || fail limit
    effect_entry=$work/review-effects/$effects
    mkdir "$effect_entry"
    printf '%s' "$1" >"$effect_entry/id"
    printf '%s' "$item" >"$effect_entry/item"
    printf '%s' "$2" >"$effect_entry/action"
    printf '%s' "$3" >"$effect_entry/path"
    printf '%s' "$4" >"$effect_entry/summary"
    emit effect "$1" "$2" "$(text_field "$3")" "$(text_field "$4")"
}
context_report() {
    emit context "$(text_field "$account")" "$(text_field "$host")" "$(text_field "$HOME")" "$(text_field "$shell")" \
        "$(text_field "$fingerprint")" "$(text_field "$cwd")" "$(text_field "$startup_root")"
}
inspect_staged() {
    [ ! -e "$work" ] || fail conflict
    mkdir "$work" "$work/bin" "$work/targets" "$work/created" "$work/review-effects"
    : >"$work/claims"
    pack_items
    printf '%s' "$count" >"$work/count"
    install_report_helper
    write_preset_helper
    PATH="$work/bin:$PATH"; export PATH
    idx=1
    while [ "$idx" -le "$count" ]; do
        sha256sum "$work/$idx/body" | awk '{print $1}' >"$work/$idx/input-digest"
        idx=$((idx + 1))
    done
    item=1
    while [ "$item" -le "$count" ]; do
        d=$work/$item
        if [ "$(cat "$d/kind")" = file ]; then inspect_file
        else
            run_child inspect
            if [ -d "$d/preset" ]; then collect_preset
            else
                while IFS= read -r id; do
                    entry="$d/effects/$id"
                    path=$(cat "$entry/path")
                    case $path in /*) ;; *) fail invalid_report ;; esac
                    action=$(cat "$entry/action")
                    claim "$path" "$action"
                    effect "$id" "$action" "$path" "$(cat "$entry/summary")"
                    case $action in blocked|link) fail unsafe_path ;; esac
                done <"$d/order"
            fi
        fi
        item=$((item + 1))
    done
    prepare_preset_targets
    legacy_discover
    item=1
    legacy_choices
    item=0
    validate_staged
    manifest_build
    printf 'reviewed' >"$stage/state"
    printf '\nAudatty inspection complete. Review and apply in the wizard.\n' >&3
}
apply_staged() { apply_verified_plan; }
context_capture || fail unsupported
if [ -n "$expected_context" ] && [ "$fingerprint" != "$expected_context" ]; then fail target_changed; fi
context_report
trap 'fail interrupted' HUP INT TERM
case $phase in inspect) inspect_staged ;; apply) apply_staged ;; *) fail invalid_report ;; esac
