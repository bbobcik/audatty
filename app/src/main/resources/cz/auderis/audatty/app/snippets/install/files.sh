require_publication_tools() {
    [ ! -f "$work/probed" ] || return 0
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
    : >"$work/probed"
}

# Discover the physical existing parent and preserve literal missing path components.
describe_target() {
    requested=$1
    case $requested in '~/'*) requested="$HOME/${requested#??}" ;; /*) ;; *) fail unsafe_path ;; esac
    plain "$requested" || fail unsafe_path
    case "$requested/" in *'/../'*|*'/./'*|*'//'*) fail unsafe_path ;; esac
    ancestor=${requested%/*}; ancestor=${ancestor:-/}
    suffix=
    while [ ! -d "$ancestor" ]; do
        [ ! -e "$ancestor" ] && [ ! -L "$ancestor" ] || fail unsafe_path
        suffix="/${ancestor##*/}$suffix"
        ancestor=${ancestor%/*}; ancestor=${ancestor:-/}
    done
    physical=$(CDPATH= cd -P "$ancestor" && pwd -P) || fail unsafe_path
    parent="${physical%/}$suffix"
    target="$parent/${requested##*/}"
    anchor=$(stat -Lc '%d:%i' -- "$ancestor") || fail unsupported
}
fingerprint() { stat -c '%d:%i:%h:%u:%g:%a:%s:%y:%z' -- "$1"; }
claim() {
    plain "$1" || fail unsafe_path
    claim_path=$( (describe_target "$1"; printf '%s' "$target") ) || fail unsafe_path
    claim_kind=${2:-file}
    while IFS= read -r prior && IFS= read -r owner && IFS= read -r prior_kind; do
        conflict=false
        case "$claim_path" in "$prior") conflict=true ;; "$prior"/*) [ "$prior_kind" = mkdir ] || conflict=true ;; esac
        case "$prior" in "$claim_path"/*) [ "$claim_kind" = mkdir ] || conflict=true ;; esac
        if "$conflict"; then
            printf '  Conflicting snippets: %s and %s at %s\n' "$(cat "$work/$owner/name")" "$(cat "$work/$item/name")" "$1" >&3
            fail conflict
        fi
    done <"$work/claims"
    printf '%s\n' "$claim_path" "$item" "$claim_kind" >>"$work/claims"
}
custom_claim() {
    describe_target "$(cat "$entry/path")"
    [ ! -L "$target" ] || fail unsafe_path
    if [ -f "$target" ]; then [ "$(stat -c %h -- "$target")" = 1 ] || fail unsafe_path; fi
    printf '%s' "$target" >"$entry/resolved"
    printf '%s' "$physical" >"$entry/base"
    printf '%s' "$anchor" >"$entry/anchor"
    claim "$target" "$(cat "$entry/action")"
}
verify_custom_claims() {
    custom_index=1
    while [ "$custom_index" -le "$count" ]; do
        custom_d=$work/$custom_index
        if [ -f "$custom_d/order" ] && [ ! -d "$custom_d/preset" ]; then
            while IFS= read -r custom_id; do
                custom_entry=$custom_d/effects/$custom_id
                describe_target "$(cat "$custom_entry/path")"
                [ ! -L "$target" ] && [ "$target" = "$(cat "$custom_entry/resolved")" ] \
                    && [ "$(stat -Lc '%d:%i' -- "$(cat "$custom_entry/base")")" = "$(cat "$custom_entry/anchor")" ] || fail target_changed
                if [ -f "$target" ]; then [ "$(stat -c %h -- "$target")" = 1 ] || fail target_changed; fi
            done <"$custom_d/order"
        fi
        custom_index=$((custom_index + 1))
    done
}
inspect_file() {
    require_publication_tools
    describe_target "$(cat "$d/path")"
    printf '%s' "$target" >"$d/target"
    printf '%s' "$anchor" >"$d/anchor"
    printf '%s' "$physical" >"$d/base"
    claim "$target"
    if [ -L "$target" ]; then
        referent=$(realpath -e -- "$target" 2>/dev/null) || fail unsafe_path
        effect file link "$referent" 'Select this resolved destination explicitly and prepare a new run.'
        fail unsafe_path
    fi
    if [ -e "$target" ]; then
        [ -f "$target" ] && [ -r "$target" ] && [ -w "$target" ] || fail unsafe_path
        [ "$(stat -c %h -- "$target")" = 1 ] || fail unsafe_path
        reserve_snapshot "$target"
        fingerprint "$target" >"$d/original-stat" || fail unsupported
        cp --preserve=all -- "$target" "$d/original" || fail unsupported
        action=replace
        if cmp -s "$d/body" "$d/original"; then action=current; fi
        if [ -f "$d/mode" ] && [ "$(cat "$d/mode")" != preserve ] && [ "$(stat -c %a -- "$target")" != "$(cat "$d/mode")" ]; then action=replace; fi
    else
        action=create
        pending="$physical"
        rest="${suffix#/}"
        nd=0
        while [ -n "$rest" ]; do
            component="${rest%%/*}"
            pending="${pending%/}/$component"
            nd=$((nd + 1))
            effect "dir-$nd" mkdir "$pending" 'Create private directory'
            if [ "$rest" = "$component" ]; then break; fi
            rest=${rest#*/}
        done
    fi
    printf '%s' "$action" >"$d/action"
    effect file "$action" "$target" 'Rendered file'
}
verify_file() {
    describe_target "$(cat "$d/path")"
    [ "$target" = "$(cat "$d/target")" ] || fail target_changed
    base=$(cat "$d/base")
    [ "$(stat -Lc '%d:%i' -- "$base")" = "$(cat "$d/anchor")" ] || fail target_changed
    cursor=$physical
    while [ "$cursor" != "$base" ]; do
        [ "$cursor" != / ] || fail target_changed
        created=$(printf '%s' "$cursor" | cksum | awk '{print $1}')
        [ -f "$work/created/$created.path" ] && [ "$(cat "$work/created/$created.path")" = "$cursor" ] \
            && [ "$(stat -Lc '%d:%i' -- "$cursor")" = "$(cat "$work/created/$created.id")" ] || fail target_changed
        cursor=${cursor%/*}; cursor=${cursor:-/}
    done
    if [ -f "$d/original-stat" ]; then
        [ ! -L "$target" ] && [ -f "$target" ] && [ "$(fingerprint "$target")" = "$(cat "$d/original-stat")" ] \
            && cmp -s "$target" "$d/original" || fail target_changed
    else
        [ ! -e "$target" ] && [ ! -L "$target" ] || fail target_changed
    fi
}
publish_file() {
    verify_file
    action=$(cat "$d/action")
    if [ "$action" = current ]; then outcome=current; return; fi
    # Create only the reviewed components. Detect a concurrently created entry at each step.
    pending="$physical"
    rest="${suffix#/}"
    while [ -n "$rest" ]; do
        component="${rest%%/*}"
        pending="${pending%/}/$component"
        mkdir -m 700 -- "$pending" || fail target_changed
        created=$(printf '%s' "$pending" | cksum | awk '{print $1}')
        printf '%s' "$pending" >"$work/created/$created.path"
        stat -Lc '%d:%i' -- "$pending" >"$work/created/$created.id" || fail io
        if [ "$rest" = "$component" ]; then break; fi
        rest=${rest#*/}
    done
    pub=$(mktemp -d -- "${target%/*}/.audatty-install.XXXXXXXX") || fail io
    chmod 700 -- "$pub" || fail unsupported
    if [ "$action" = replace ]; then
        cp --preserve=all -- "$target" "$pub/next" || fail unsupported
        [ "$(stat -c '%a:%u:%g' "$target")" = "$(stat -c '%a:%u:%g' "$pub/next")" ] || fail unsupported
    fi
    cat "$d/body" >"$pub/next" || fail io
    if [ "$action" = replace ]; then
        cp --attributes-only --preserve=all -- "$target" "$pub/next" || fail unsupported
        [ "$(stat -c '%a:%u:%g' "$target")" = "$(stat -c '%a:%u:%g' "$pub/next")" ] || fail unsupported
    fi
    mode=preserve
    if [ -f "$d/mode" ]; then mode=$(cat "$d/mode"); fi
    if [ "$action" = create ] && [ "$mode" = preserve ]; then mode=600; fi
    if [ "$mode" != preserve ]; then
        chmod "$mode" "$pub/next" && [ "$(stat -c %a -- "$pub/next")" = "$mode" ] || fail unsupported
    fi
    if [ "$action" = replace ]; then
        verify_file
        mv -fT -- "$pub/next" "$target" || fail io
    else
        verify_file
        resolved=$(CDPATH= cd -P "${target%/*}/" && pwd -P) || fail target_changed
        [ "${resolved%/}/${target##*/}" = "$target" ] || fail target_changed
        mv -nT -- "$pub/next" "$target" && [ ! -e "$pub/next" ] || fail target_changed
    fi
    rmdir -- "$pub"; pub=
    outcome=installed
}
