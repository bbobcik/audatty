legacy_candidate() {
    source=$1
    [ -f "$source" ] && [ ! -L "$source" ] && [ "$(stat -c %h -- "$source")" = 1 ] && [ "$(stat -c %s -- "$source")" -le 1048576 ] || return 0
    sum=$(sha256sum "$source" | awk '{print $1}')
    recognized=$(legacy_catalog | awk -F';' -v sum="$sum" '$3==sum {print $2; exit}')
    first=1; last=$(awk 'END {print NR}' "$source"); kind=whole
    if [ -z "$recognized" ]; then
        region=$(awk '/^# >>> Audatty [a-z0-9-]+ >>>$/ {if(start)exit; start=NR; id=$4} /^# <<< Audatty [a-z0-9-]+ <<</ {if(start && $4==id){print id, start, NR; exit}}' "$source")
        [ -n "$region" ] || return 0
        recognized=${region%% *}; rest=${region#* }; first=${rest%% *}; last=${rest##* }; kind=block
        legacy_catalog | grep -q ";$recognized;" || return 0
        for target_entry in "$work"/targets/*; do
            [ -f "$target_entry/path" ] || continue
            [ "$(cat "$target_entry/path")" != "$source" ] || return 0
        done
    fi
    candidate=l$(printf '%s\n%s' "$source" "$recognized" | sha256sum | cut -c1-16)
    entry=$work/legacy/$candidate
    [ ! -e "$entry" ] || return 0
    mkdir "$entry"
    printf '%s' "$source" >"$entry/path"
    printf '%s' "$recognized" >"$entry/snippet"
    printf '%s' "$first" >"$entry/first"
    printf '%s' "$last" >"$entry/last"
    printf '%s' "$kind" >"$entry/kind"
    fingerprint "$source" >"$entry/original-stat"
    reserve_snapshot "$source"
    cp --preserve=all -- "$source" "$entry/original" || fail io
    printf '%s' false >"$entry/move"; printf '%s' false >"$entry/rename"; printf '%s' false >"$entry/comment"
    [ "$(find "$work/legacy" -mindepth 1 -maxdepth 1 -type d | wc -l)" -le 256 ] || fail limit
}
legacy_discover() {
    mkdir "$work/legacy"
    for source in "$HOME/.bashrc" "$HOME/.bash_profile" "$HOME/.bash_login" "$HOME/.profile" \
        "$HOME"/.bashrc.d/* "${ZDOTDIR:-$HOME}/.zshrc" "${ZDOTDIR:-$HOME}/.zprofile" \
        "${ZDOTDIR:-$HOME}"/.zshrc.d/* "${XDG_CONFIG_HOME:-$HOME/.config}/fish/config.fish" \
        "${XDG_CONFIG_HOME:-$HOME/.config}"/fish/conf.d/*.fish; do
        legacy_candidate "$source"
    done
}
legacy_choose() {
    candidate=$1; move=$2; rename=$3; comment=$4; directory=$5; basename=$6
    if [ "$move" != true ] && [ "$rename" != true ] && [ "$comment" != true ]; then return; fi
    entry=$work/legacy/$candidate
    [ -d "$entry" ] || fail target_changed
    source=$(cat "$entry/path")
    if [ "$move" != true ]; then directory=${source%/*}; fi
    if [ "$rename" != true ]; then basename=${source##*/}; fi
    case $directory in '~/'*) directory="$HOME/${directory#??}" ;; esac
    case $basename in ''|*/*|.|..) fail unsafe_path ;; esac
    plain "$basename" && plain "$directory" || fail unsafe_path
    destination=$directory/$basename
    if [ "$move" = true ] || [ "$rename" = true ]; then [ "$destination" != "$source" ] || fail conflict; fi
    describe_target "$destination"
    [ "$(stat -c %d -- "$source")" = "$(stat -c %d -- "$physical")" ] || fail unsupported
    if [ "$destination" != "$source" ]; then [ ! -e "$destination" ] && [ ! -L "$destination" ] || fail target_changed; fi
    backup="$HOME/.audatty-snippet-backups/$run-$revision/$candidate"
    composed_target=false
    for target_entry in "$work"/targets/*; do
        [ -f "$target_entry/path" ] || continue
        if [ "$(cat "$target_entry/path")" = "$source" ]; then composed_target=true; fi
    done
    if ! "$composed_target"; then claim "$source" replace; fi
    claim "$backup" create
    if [ "$destination" != "$source" ]; then claim "$destination" create; fi
    printf '%s' "$move" >"$entry/move"; printf '%s' "$rename" >"$entry/rename"; printf '%s' "$comment" >"$entry/comment"
    printf '%s' "$target" >"$entry/destination"
    printf '%s' "$physical" >"$entry/base"
    printf '%s' "$anchor" >"$entry/anchor"
    printf '%s' "$suffix" >"$entry/suffix"
    printf '%s' "$backup" >"$entry/backup"
    legacy_plan_parent "$backup" "backup-$candidate"
    legacy_plan_parent "$destination" "destination-$candidate"
    effect "backup-$candidate" create "$backup" 'Preserve the original outside startup include paths'
    if [ "$comment" = true ]; then
        sed "$(cat "$entry/first"),$(cat "$entry/last")s/^/# /" "$entry/original" >"$entry/commented"
        effect "comment-$candidate" replace "$source" 'Comment the recognized legacy snippet'
    fi
    if [ "$move" = true ] || [ "$rename" = true ]; then
        [ "$(cat "$entry/kind")" = whole ] || fail conflict
        for target_entry in "$work"/targets/*; do
            [ -f "$target_entry/path" ] || continue
            [ "$(cat "$target_entry/path")" != "$source" ] || fail conflict
        done
        effect "relocate-$candidate" create "$target" 'Relocate the legacy file on the same filesystem'
    elif [ "$comment" = true ]; then
        for target_entry in "$work"/targets/*; do
            [ -f "$target_entry/path" ] || continue
            if [ "$(cat "$target_entry/path")" = "$source" ]; then
                [ "$(cat "$entry/kind")" = whole ] || fail conflict
                sed "$(cat "$entry/first"),$(cat "$entry/last")s/^/# /" "$target_entry/body" >"$target_entry/combined"
                mv -- "$target_entry/combined" "$target_entry/body"
                printf '%s' "$target_entry" >"$entry/composed"
            fi
        done
    fi
    printf '%s' "$source" >"$entry/path"
}
legacy_plan_parent() {
    planned_path=$1; prefix=$2
    describe_target "$planned_path"
    pending=$physical; rest=${suffix#/}; number=0
    while [ -n "$rest" ]; do
        component=${rest%%/*}; pending=$pending/$component; number=$((number + 1))
        effect "$prefix-$number" mkdir "$pending" 'Create private migration directory'
        if [ "$rest" = "$component" ]; then break; fi
        rest=${rest#*/}
    done
}
legacy_manifest() {
    for entry in "$work"/legacy/*; do
        [ -d "$entry" ] || continue
        candidate=${entry##*/}
        for field in backup comment destination first kind last move path rename snippet; do
            [ -f "$entry/$field" ] || continue
            manifest_field migration "$candidate" "$field" "$(cat "$entry/$field")"
        done
    done
}
legacy_private_parent() {
    location=$1
    case $location in "$HOME"/*) ;; *) fail unsafe_path ;; esac
    cursor=$HOME
    remainder=${location#"$HOME"/}
    while [ -n "$remainder" ]; do
        part=${remainder%%/*}; cursor=$cursor/$part
        [ ! -L "$cursor" ] || fail unsafe_path
        if [ ! -e "$cursor" ]; then mkdir -m 700 -- "$cursor" || fail io; fi
        [ -d "$cursor" ] || fail unsafe_path
        [ "$(stat -c '%u:%a' -- "$cursor")" = "$(id -u):700" ] || fail unsafe_path
        if [ "$remainder" = "$part" ]; then break; fi
        remainder=${remainder#*/}
    done
}
legacy_backup_all() {
    for entry in "$work"/legacy/*; do
        [ -f "$entry/backup" ] || continue
        source=$(cat "$entry/path"); backup=$(cat "$entry/backup")
        [ "$(fingerprint "$source")" = "$(cat "$entry/original-stat")" ] && cmp -s "$source" "$entry/original" || fail target_changed
        legacy_private_parent "${backup%/*}"
        [ ! -e "$backup" ] && [ ! -L "$backup" ] || fail target_changed
        cp -n --preserve=all -- "$entry/original" "$backup" && cmp -s "$backup" "$entry/original" || fail io
        legacy_directory_results "backup-${entry##*/}"
        emit effect-result "backup-${entry##*/}" installed
    done
}
legacy_directory_results() {
    migration_prefix=$1
    for migration_effect in "$work"/review-effects/*; do
        [ -f "$migration_effect/id" ] || continue
        migration_id=$(cat "$migration_effect/id")
        case $migration_id in "$migration_prefix"-*)
            if [ "$(cat "$migration_effect/action")" = mkdir ] && [ -d "$(cat "$migration_effect/path")" ]; then emit effect-result "$migration_id" installed; fi ;;
        esac
    done
}
legacy_verify_all() {
    for entry in "$work"/legacy/*; do
        [ -f "$entry/backup" ] || continue
        source=$(cat "$entry/path"); destination=$(cat "$entry/destination")
        [ ! -L "$source" ] && [ -f "$source" ] && [ "$(fingerprint "$source")" = "$(cat "$entry/original-stat")" ] && cmp -s "$source" "$entry/original" || fail target_changed
        if [ "$destination" != "$source" ]; then
            describe_target "$destination"
            [ "$target" = "$destination" ] && [ ! -e "$destination" ] && [ ! -L "$destination" ] \
                && [ "$(stat -Lc '%d:%i' -- "$(cat "$entry/base")")" = "$(cat "$entry/anchor")" ] \
                && [ "$(stat -c %d -- "$source")" = "$(stat -c %d -- "$physical")" ] || fail target_changed
        fi
    done
}
legacy_apply() {
    item=1
    for entry in "$work"/legacy/*; do
        [ -f "$entry/backup" ] || continue
        source=$(cat "$entry/path"); destination=$(cat "$entry/destination"); candidate=${entry##*/}
        if [ "$destination" != "$source" ]; then [ ! -e "$destination" ] && [ ! -L "$destination" ] || fail target_changed; fi
        if [ "$(cat "$entry/comment")" = true ] && [ ! -f "$entry/composed" ]; then
            [ "$(fingerprint "$source")" = "$(cat "$entry/original-stat")" ] || fail target_changed
            temp=$(mktemp "${source%/*}/.audatty-comment.XXXXXXXX") || fail io
            cp --preserve=all -- "$source" "$temp" && cat "$entry/commented" >"$temp" || fail io
            cp --attributes-only --preserve=all -- "$source" "$temp" || fail unsupported
            mv -fT -- "$temp" "$source" || fail io
            emit effect-result "comment-$candidate" installed
        elif [ "$(cat "$entry/comment")" = true ]; then
            composed=$(cat "$entry/composed")
            cmp -s "$source" "$composed/body" || fail target_changed
            emit effect-result "comment-$candidate" installed
        fi
        if [ "$destination" != "$source" ]; then
            describe_target "$destination"
            [ "$target" = "$destination" ] && [ "$(stat -c '%d:%i' -- "$(cat "$entry/base")")" = "$(cat "$entry/anchor")" ] || fail target_changed
            [ "$(stat -c %d -- "$source")" = "$(stat -c %d -- "$physical")" ] || fail target_changed
            pending=$physical; rest=${suffix#/}
            while [ -n "$rest" ]; do
                component=${rest%%/*}; pending=$pending/$component
                mkdir -m 700 -- "$pending" || fail target_changed
                if [ "$rest" = "$component" ]; then break; fi
                rest=${rest#*/}
            done
            legacy_directory_results "destination-$candidate"
            mv -nT -- "$source" "$destination" && [ ! -e "$source" ] || fail io
            emit effect-result "relocate-$candidate" installed
        fi
    done
}
