decode_hex() {
    escaped=$(printf '%s' "$1" | awk '{ for (i=1; i<=length($0); i+=2) { a=index("0123456789abcdef",substr($0,i,1))-1; b=index("0123456789abcdef",substr($0,i+1,1))-1; if(a<0||b<0)exit 1; printf "\\%03o", a*16+b } }') || fail invalid_report
    printf '%b' "$escaped"
}
manifest_value() {
    value=$(awk -F';' -v k="$1" -v id="$2" -v f="$3" '$1==k && $2==id && $3==f {print $4; n++} END {if(n!=1)exit 1}' "$manifest_file") || fail invalid_report
    decode_hex "$value"
}
publication_gate() {
    command -v flock >/dev/null 2>&1 || fail prerequisite
    gate=/tmp/.audatty-install-control-$(id -u)
    if [ ! -e "$gate" ]; then mkdir -m 700 -- "$gate" || [ -d "$gate" ] || fail prerequisite; fi
    [ ! -L "$gate" ] && [ -d "$gate" ] && [ "$(stat -c '%u:%a' -- "$gate")" = "$(id -u):700" ] || fail unsafe_path
    [ ! -L "$gate/publication" ] || fail unsafe_path
    exec 7>"$gate/publication"
    flock -w 10 7 || fail conflict
}
verify_staged_work() {
    [ -z "$(find "$work" -type l -print -quit)" ] || fail unsafe_path
    expected_count=0
    while IFS=';' read -r kind id field value; do
        [ "$kind" = state ] && [ "$field" = path ] || continue
        relative=$(decode_hex "$value")
        case "$relative" in ./*) ;; *) fail unsafe_path ;; esac
        case "$relative/" in *'/../'*|*'/./'*'/./'*) fail unsafe_path ;; esac
        [ -f "$work/$relative" ] && [ ! -L "$work/$relative" ] || fail target_changed
        expected=$(manifest_value state "$id" digest)
        [ "$(sha256sum "$work/$relative" | awk '{print $1}')" = "$expected" ] || fail target_changed
        expected_count=$((expected_count + 1))
    done <"$manifest_file"
    [ "$(find "$work" -type f | wc -l | tr -d ' ')" = "$expected_count" ] || fail target_changed
}
apply_verified_plan() {
    [ "$approved" != '' ] && [ -f "$stage/manifest" ] || fail invalid_report
    manifest_file=$(mktemp "$stage/.manifest.XXXXXXXX") || fail io
    cp -- "$stage/manifest" "$manifest_file" || fail io
    [ "$(sha256sum "$manifest_file" | awk '{print $1}')" = "$approved" ] || fail target_changed
    [ "$(manifest_value context target fingerprint)" = "$fingerprint" ] || fail target_changed
    expires=$(manifest_value deadline window expires)
    case $expires in ''|*[!0-9]*) fail invalid_report ;; esac
    [ "$(date +%s)" -lt "$expires" ] || fail target_changed
    pinned_work=$(mktemp -d "$stage/.work.XXXXXXXX") || fail io
    cp -a -- "$work/." "$pinned_work/" || fail io
    work=$pinned_work
    verify_staged_work
    count=$(cat "$work/count")
    PATH="$work/bin:$PATH"; export PATH
    publication_gate
    item=0
    verify_custom_claims
    # Validate every runner-owned target before beginning the batch.
    item=1
    while [ "$item" -le "$count" ]; do
        d=$work/$item
        if [ "$(cat "$d/kind")" = file ]; then verify_file; fi
        item=$((item + 1))
    done
    for d in "$work"/targets/*; do [ -d "$d" ] || continue; item=$(cat "$d/last"); verify_file; done
    item=1
    legacy_verify_all
    [ "$(date +%s)" -lt "$expires" ] || fail target_changed
    mkdir "$stage/claimed" || fail target_changed
    printf 'applying' >"$stage/state"
    item=1
    legacy_backup_all
    mkdir "$work/reported-effects"
    defer_results=true
    item=1
    while [ "$item" -le "$count" ]; do
        d=$work/$item
        outcome=current
        if [ "$(cat "$d/kind")" = file ]; then publish_file
        elif [ -d "$d/preset" ]; then publish_preset_target
        else
            run_child apply
            any_installed=false; any_skipped=false
            while IFS= read -r id; do
                entry=$d/effects/$id
                if [ ! -f "$entry/result" ]; then child_error=${child_error:-invalid_report}; continue; fi
                result=$(cat "$entry/result")
                emit effect-result "$id" "$result"
                case $result in installed) any_installed=true ;; skipped) any_skipped=true ;; esac
            done <"$d/order"
            [ -z "$child_error" ] || fail "$child_error"
            if "$any_installed" && "$any_skipped"; then outcome=partial
            elif "$any_installed"; then outcome=installed
            elif "$any_skipped"; then outcome=skipped
            else outcome=current; fi
        fi
        if [ ! -d "$d/preset" ]; then printf '%s' "$outcome" >"$work/$item/outcome"; fi
        report_runner_effects
        item=$((item + 1))
    done
    legacy_apply
    report_runner_effects
    defer_results=false
    item=1
    while [ "$item" -le "$count" ]; do
        emit result "$(cat "$work/$item/outcome")"
        item=$((item + 1))
    done
    item=0
    defer_results=false
    emit end
    printf '\nAudatty installation complete. Start the applicable shell or application to activate its settings.\n' >&3
}
report_runner_effects() {
    saved_item=$item
    idx=1
    while [ "$idx" -le "$(find "$work/review-effects" -mindepth 1 -maxdepth 1 -type d | wc -l)" ]; do
        entry=$work/review-effects/$idx
        item=$(cat "$entry/item"); id=$(cat "$entry/id")
        # Custom and migration effects already report at the point of mutation.
        case $id in backup-*|comment-*|relocate-*|destination-*) ;; *)
            if [ ! -e "$work/reported-effects/$idx" ] && [ -f "$work/$item/outcome" ] && { [ "$(cat "$work/$item/kind")" = file ] || [ -d "$work/$item/preset" ]; }; then
                emit effect-result "$id" "$(cat "$work/$item/outcome")"
                : >"$work/reported-effects/$idx"
            fi ;;
        esac
        idx=$((idx + 1))
    done
    item=$saved_item
}
