manifest_field() {
    if [ "${manifest_previous:-}" != "$1/$2" ]; then
        manifest_records=$((${manifest_records:-0} + 1)); manifest_previous=$1/$2
        [ "$manifest_records" -le 2048 ] || fail limit
    fi
    printf '%s;%s;%s;%s\n' "$1" "$2" "$3" "$(text_field "$4")" >>"$stage/manifest"
}
manifest_context() {
    manifest_field context target account "$account"
    manifest_field context target cwd "$cwd"
    manifest_field context target fingerprint "$fingerprint"
    manifest_field context target home "$HOME"
    manifest_field context target host "$host"
    manifest_field context target shell "$shell"
    manifest_field context target startup-root "$startup_root"
}
manifest_build() {
    printf 'audatty-plan;2\n' >"$stage/manifest"
    manifest_context
    idx=1
    while [ "$idx" -le "$count" ]; do
        manifest_field input "i$idx" source "$(cat "$work/$idx/input-digest")"
        idx=$((idx + 1))
    done
    idx=1
    while [ "$idx" -le "$effects" ]; do
        entry=$work/review-effects/$idx
        manifest_field effect "e$idx" action "$(cat "$entry/action")"
        manifest_field effect "e$idx" id "$(cat "$entry/id")"
        manifest_field effect "e$idx" item "$(cat "$entry/item")"
        manifest_field effect "e$idx" path "$(cat "$entry/path")"
        manifest_field effect "e$idx" summary "$(cat "$entry/summary")"
        idx=$((idx + 1))
    done
    legacy_manifest
    validation_manifest
    # The private work tree holds the original baselines and prepared contents.
    [ -z "$(find "$work" -type l -print -quit)" ] || fail unsafe_path
    (cd "$work" && find . -type f | LC_ALL=C sort) >"$stage/state-paths"
    idx=0
    while IFS= read -r relative; do
        plain "$relative" || fail unsafe_path
        idx=$((idx + 1))
        [ "$idx" -le 4096 ] || fail limit
        manifest_field state "s$idx" digest "$(sha256sum "$work/$relative" | awk '{print $1}')"
        manifest_field state "s$idx" path "$relative"
    done <"$stage/state-paths"
    expires=$(date +%s); expires=$((expires + 600))
    printf '%s' "$expires" >"$stage/deadline"
    manifest_field deadline window expires "$expires"
    [ "$(wc -c <"$stage/manifest")" -le 1048576 ] || fail limit
    [ "$((manifest_records + sequence + ($(wc -c <"$stage/manifest") + 2047) / 2048 + 1))" -le 2048 ] || fail limit
    [ "$(du -sb "$work" | awk '{print $1}')" -le 67108864 ] || fail limit
    digest=$(sha256sum "$stage/manifest" | awk '{print $1}')
    offset=0
    # Hex chunks fit below the private OSC frame bound.
    od -An -v -tx1 "$stage/manifest" | tr -d ' \n' | fold -w 4096 >"$stage/chunks"
    while IFS= read -r chunk || [ -n "$chunk" ]; do
        emit manifest-chunk "$offset" "$chunk"
        offset=$((offset + ${#chunk} / 2))
    done <"$stage/chunks"
    emit inspection-end "$sequence" "$effects" "$(wc -c <"$stage/manifest" | tr -d ' ')" "$expires" "$digest"
}
