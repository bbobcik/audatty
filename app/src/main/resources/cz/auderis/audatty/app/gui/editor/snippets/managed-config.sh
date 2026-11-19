# Shared by the Readline and tmux presets. All changes run inside the reviewed sh command.
set -eu
umask 077
# Audatty managed-config install contract v1
audatty_preset_phase=standalone
if [ "${AUDATTY_INSTALL_PROTOCOL:-}" = 1 ] && [ "${1:-}" = "${AUDATTY_INSTALL_PHASE:-}" ]; then
    case ${1:-} in inspect|apply) audatty_preset_phase=$1 ;; esac
fi

fail() { printf 'Audatty: %s\n' "$1" >&2; exit 1; }
case ${HOME:-} in /*) ;; *) fail 'Set HOME to the absolute account home and retry.' ;; esac

install_block() {
    selected=$1
    id=$2
    preamble=$3
    if [ "$audatty_preset_phase" != standalone ]; then
        write_settings | audatty-install-preset block "$selected" "$id" "$preamble"
        return
    fi
    begin="# >>> Audatty $id >>>"
    end="# <<< Audatty $id <<<"
    dest=$selected
    if [ -L "$selected" ]; then
        [ -f "$selected" ] || fail "Repair the configuration link at $selected and retry."
        dest=$(realpath "$selected") || fail "Resolve the configuration link at $selected and retry."
    fi
    lock=$dest.audatty-lock
    mkdir "$lock" 2>/dev/null || fail "Cannot lock $dest. Check the parent directory and any previous installer at $lock."
    trap 'rm -f "$lock/original" "$lock/next"; rmdir "$lock"' 0
    trap 'exit 1' HUP INT TERM
    original=$lock/original
    next=$lock/next
    existed=false
    if [ -e "$dest" ] || [ -L "$dest" ]; then
        [ -f "$dest" ] && [ -r "$dest" ] && [ -w "$dest" ] || fail "Check that $dest is a writable regular file and retry."
        cp -p "$dest" "$original" && cp -p "$original" "$next" || fail "Cannot preserve $dest. Check ownership and permissions."
        existed=true
    else
        : > "$original"
    fi
    # Validate the entire marker pair before constructing a replacement.
    bounds=$(awk -v first="$begin" -v last="$end" '
        { sub(/\r$/, "") }
        $0 == first { if (start || stop) bad=1; start=NR }
        $0 == last  { if (!start || stop) bad=1; stop=NR }
        END { if (bad || (start && !stop)) exit 1; print start+0, stop+0 }
    ' "$original") || fail "Repair the $id block markers in $selected and retry."
    start=${bounds% *}
    stop=${bounds#* }
    {
        if [ "$start" -gt 0 ]; then
            head -n "$((start - 1))" "$original"
        else
            cat "$original"
            if [ -s "$original" ] && [ -n "$(tail -c 1 "$original")" ]; then printf '\n'; fi
            if ! "$existed" && [ -n "$preamble" ]; then printf '%s\n' "$preamble"; fi
        fi
        printf '%s\n' "$begin"
        write_settings
        printf '%s\n' "$end"
        if [ "$stop" -gt 0 ]; then tail -n "+$((stop + 1))" "$original"; fi
    } > "$next"
    if "$existed"; then
        [ "$selected" -ef "$dest" ] && cmp -s "$dest" "$original" || fail "$selected changed during installation. Review it and retry."
        if cmp -s "$original" "$next"; then
            printf 'Already installed in %s.\n' "$selected"
        else
            mv -f "$next" "$dest" || fail "Cannot replace $selected. Check directory permissions and retry."
            printf 'Updated %s.\n' "$selected"
        fi
    else
        if [ -e "$selected" ] || [ -L "$selected" ]; then fail "$selected appeared during installation. Review it and retry."; fi
        mv "$next" "$dest" || fail "Cannot create $selected. Check directory permissions and retry."
        printf 'Created %s.\n' "$selected"
    fi
    printf 'To undo, remove the block from "%s" through "%s" in %s.\n' "$begin" "$end" "$selected"
}
