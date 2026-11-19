# Builder for bundled presets. The coordinator owns snapshotting, review and publication.
write_preset_helper() {
    cat >"$work/bin/audatty-install-preset" <<'AUDATTY_PRESET'
#!/bin/sh
set -eu
[ "$AUDATTY_INSTALL_PHASE" = inspect ] || exit 0
d=$AUDATTY_INSTALL_WORK
mkdir "$d/preset"
p=$d/preset
reject() { sh "$AUDATTY_REPORT_HELPER" failure "$1"; exit 1; }
mode=preserve
kind=block
preamble=
id=$(cat "$d/name")
case $1 in
    startup)
        shell=$(cat "$d/shell")
        case $shell in
            bash)
                target=$HOME/.bashrc
                for login in "$HOME/.bash_profile" "$HOME/.bash_login" "$HOME/.profile"; do
                    if [ -f "$login" ]; then
                        grep -Eq '^[[:space:]]*(source|\.)[[:space:]]+[^;#]*\.bashrc' "$login" || reject prerequisite
                        break
                    fi
                done
                if [ ! -f "$HOME/.bash_profile" ] && [ ! -f "$HOME/.bash_login" ] && [ ! -f "$HOME/.profile" ]; then
                    note='Start an interactive non-login Bash to read .bashrc.'
                else note='Start a new interactive Bash.'; fi ;;
            zsh)
                if [ -z "${ZDOTDIR:-}" ] && [ -f "$HOME/.zshenv" ] && grep -q ZDOTDIR "$HOME/.zshenv"; then reject prerequisite; fi
                target=${ZDOTDIR:-$HOME}/.zshrc; note='Start a new interactive Zsh.' ;;
            fish)
                target=${XDG_CONFIG_HOME:-$HOME/.config}/fish/config.fish; note='Start a new interactive fish.' ;;
            *) reject unsupported ;;
        esac
        [ "$id" != sudo-askpass ] || [ ! -f "$target" ] || awk '
            /^# >>> Audatty sudo-askpass >>>$/ { managed=1; next }
            /^# <<< Audatty sudo-askpass <<</ { managed=0; next }
            !managed && /^[[:space:]]*(alias[[:space:]]+sudo=|function[[:space:]]+sudo([[:space:]]|$)|sudo[[:space:]]*\(\))/ { exit 1 }
        ' "$target" || reject conflict
        sed '1,/^# Audatty interactive body$/d' "$d/body" >"$p/interactive"
        [ -s "$p/interactive" ] || reject invalid_report
        if [ "$shell" = fish ]; then
            { printf 'if status is-interactive\n'; cat "$p/interactive"; printf '\nend\n'; } >"$p/content"
        else
            { printf 'case $- in *i*)\n'; cat "$p/interactive"; printf '\n;; esac\n'; } >"$p/content"
        fi ;;
    block)
        target=$2; id=$3; preamble=$4
        case $id in readline-editing) note='Reopen the Readline application.' ;; *) note='Start a new tmux server.' ;; esac
        cat >"$p/content"
        if [ "$id" = tmux-session-defaults ] && ! grep -q '^set -g allow-passthrough on$' "$p/content"; then
            note='Start a new tmux server. Passthrough omitted: verify tmux support and enable allow-passthrough if available.'
        fi ;;
    public-key)
        target=$HOME/.ssh/authorized_keys
        [ ! -L "$HOME/.ssh" ] && [ ! -L "$target" ] || reject unsafe_path
        if [ -d "$HOME/.ssh" ]; then
            [ "$(stat -c '%u:%a' -- "$HOME/.ssh")" = "$(id -u):700" ] || reject prerequisite
        fi
        kind=key; mode=600; note='Authorize the selected SSH public key for this account.'
        printf '%s\n' "$2" >"$p/content" ;;
    companion)
        command -v python3 >/dev/null || reject prerequisite
        kind=whole; mode=700; target=$HOME/.local/bin/audatty-tmux-timeout
        note='Install the tmux timeout companion as a private executable.'
        cat >"$p/content" ;;
    *) reject invalid_report ;;
esac
printf '%s' "$target" >"$p/path"
printf '%s' "$kind" >"$p/kind"
printf '%s' "$id" >"$p/id"
printf '%s' "$preamble" >"$p/preamble"
printf '%s' "$mode" >"$p/mode"
printf '%s' "$note" >"$p/note"
AUDATTY_PRESET
    chmod 700 "$work/bin/audatty-install-preset"
}
compose_block() {
    begin="# >>> Audatty $block_id >>>"
    end="# <<< Audatty $block_id <<<"
    bounds=$(awk -v first="$begin" -v last="$end" '
        { sub(/\r$/, "") }
        $0 == first { if (a || b) bad=1; a=NR }
        $0 == last { if (!a || b) bad=1; b=NR }
        END { if (bad || (a && !b)) exit 1; print a+0, b+0 }
    ' "$t/body") || fail conflict
    start=${bounds% *}; stop=${bounds#* }
    if [ "$start" -gt 0 ]; then
        { head -n "$((start - 1))" "$t/body"; tail -n "+$((stop + 1))" "$t/body"; } >"$t/outside"
    else cp "$t/body" "$t/outside"; fi
    position=$(awk -v id="$block_id" -v start="$start" '
        BEGIN {rank["color-prompt"]=1; rank["shell-integration"]=2; rank["timeout"]=3; wanted=rank[id]}
        wanted && NF==5 && $1=="#" && $3=="Audatty" && $4 in rank {
            if ($2=="<<<" && $5=="<<<" && rank[$4]<wanted) lower=NR
            if ($2==">>>" && $5==">>>" && rank[$4]>wanted && !upper) upper=NR
        }
        END {
            if (upper && lower>=upper) exit 1
            pos=start ? start-1 : NR
            if (pos<lower) pos=lower
            if (upper && pos>=upper) pos=upper-1
            print pos
        }
    ' "$t/outside") || fail conflict
    {
        head -n "$position" "$t/outside" >"$t/prefix"; cat "$t/prefix"
        if [ -s "$t/prefix" ] && [ -n "$(tail -c 1 "$t/prefix")" ]; then printf '\n'; fi
        if [ ! -f "$t/seed" ] && [ -s "$p/preamble" ]; then cat "$p/preamble"; printf '\n'; fi
        printf '%s\n' "$begin"
        cat "$p/content"
        if [ -s "$p/content" ] && [ -n "$(tail -c 1 "$p/content")" ]; then printf '\n'; fi
        printf '%s\n' "$end"
        tail -n "+$((position + 1))" "$t/outside"
    } >"$t/next"
    mv -- "$t/next" "$t/body"
}
collect_preset() {
    require_publication_tools
    p=$d/preset
    selected=$(cat "$p/path")
    name=$(cat "$d/name")
    if [ -L "$selected" ]; then
        case $name in
            readline-editing|tmux-session-defaults)
                selected=$(realpath -e -- "$selected") || fail unsafe_path
                printf '%s' "$selected" >"$p/referent" ;;
            *) fail unsafe_path ;;
        esac
    fi
    describe_target "$selected"
    checked_path="$target"
    index=$(printf '%s' "$checked_path" | cksum | awk '{print $1}')
    t=$work/targets/$index
    kind=$(cat "$p/kind")
    if [ -d "$t" ]; then
        [ "$checked_path" = "$(cat "$t/path")" ] && [ "$kind" = block ] && [ "$(cat "$t/kind")" = block ] || fail conflict
    else
        mkdir "$t"
        printf '%s' "$checked_path" >"$t/path"; printf '%s' "$kind" >"$t/kind"
        cp "$p/mode" "$t/mode"
        if [ -e "$checked_path" ]; then
            [ -f "$checked_path" ] && [ ! -L "$checked_path" ] || fail unsafe_path
            reserve_snapshot "$checked_path"
            fingerprint "$checked_path" >"$t/seed-stat"
            cp -- "$checked_path" "$t/seed" || fail io
            cp "$t/seed" "$t/body"
        else : >"$t/body"; fi
    fi
    block_id=$(cat "$p/id")
    cp "$t/body" "$p/before"
    case $kind in
        block) compose_block ;;
        whole) cp "$p/content" "$t/body" ;;
        key)
            key_kind=$(awk '{print $1; exit}' "$p/content")
            key_data=$(awk '{print $2; exit}' "$p/content")
            if ! awk -v k="$key_kind" -v b="$key_data" '
                /^[[:space:]]*#/ {next}
                {for(i=1;i<NF;i++) if($i==k && $(i+1)==b) found=1} END {exit !found}' "$t/body"; then
                if [ -s "$t/body" ] && [ -n "$(tail -c 1 "$t/body")" ]; then printf '\n' >>"$t/body"; fi
                cat "$p/content" >>"$t/body"
            fi ;;
        *) fail invalid_report ;;
    esac
    printf '%s' "$index" >"$p/target"
    printf '%s\n' "$item" >>"$t/owners"
    printf '%s' "$item" >"$t/last"
    if [ ! -f "$t/seed" ]; then action=create
    elif cmp -s "$p/before" "$t/body" && { [ "$(cat "$t/mode")" = preserve ] || [ "$(stat -c %a "$checked_path")" = "$(cat "$t/mode")" ]; }; then action=current
    else action=replace; fi
    printf '%s' "$action" >"$p/action"
    effect "$block_id" "$action" "$checked_path" "$(cat "$p/note")"
}
publish_preset_target() {
    t="$work/targets/$(cat "$d/preset/target")"
    [ "$item" = "$(cat "$t/last")" ] || return 0
    for_item=$item
    while IFS= read -r contributor; do
        p="$work/$contributor/preset"
        if [ "$(cat "$p/kind")" = key ]; then
            [ ! -L "$HOME/.ssh" ] && [ ! -L "$HOME/.ssh/authorized_keys" ] || fail target_changed
            if [ -d "$HOME/.ssh" ]; then
                [ "$(stat -c '%u:%a' -- "$HOME/.ssh")" = "$(id -u):700" ] || fail target_changed
            fi
        fi
        selected=$(cat "$p/path")
        if [ -f "$p/referent" ]; then
            [ -L "$selected" ] && [ "$(realpath -e -- "$selected")" = "$(cat "$p/referent")" ] || fail target_changed
            selected=$(cat "$p/referent")
        fi
        describe_target "$selected"
        [ "$target" = "$(cat "$t/path")" ] || fail target_changed
    done <"$t/owners"
    d=$t; publish_file
    while IFS= read -r item; do
        result=$outcome
        [ "$(cat "$work/$item/preset/action")" != current ] || result=current
        printf '%s' "$result" >"$work/$item/outcome"
        emit result "$result"; printf '  %s: %s\n' "$(cat "$work/$item/name")" "$result" >&3
    done <"$t/owners"
    item=$for_item; d=$work/$item
}
prepare_preset_targets() {
    for t in "$work"/targets/*; do
        [ -d "$t" ] || continue
        item=$(cat "$t/last"); d="$t"
        inspect_file
        if [ -f "$t/seed" ]; then
            [ -f "$t/original" ] && cmp -s "$t/original" "$t/seed" \
                && [ "$(cat "$t/original-stat")" = "$(cat "$t/seed-stat")" ] || fail target_changed
        else [ ! -f "$t/original" ] || fail target_changed; fi
    done
}
