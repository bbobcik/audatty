# Parse copies only. Never source the account's startup files during inspection.
validate_staged() {
    mkdir "$work/validation"
    mkdir "$work/parser-home"
    validation_index=0
    for validation_target in "$work"/targets/* "$work"/[0-9]*; do
        [ -d "$validation_target" ] || continue
        if [ -f "$validation_target/owners" ]; then
            owner=$(head -n 1 "$validation_target/owners")
            [ "$(cat "$work/$owner/preset/kind")" = block ] || continue
        else
            [ -f "$validation_target/kind" ] && [ "$(cat "$validation_target/kind")" = file ] || continue
            owner=${validation_target##*/}
        fi
        validation_shell=$(cat "$work/$owner/shell")
        case $validation_shell in bash|zsh|fish) ;; *) continue ;; esac
        validation_index=$((validation_index + 1))
        v=$work/validation/v$validation_index; mkdir "$v"
        if [ -f "$validation_target/target" ]; then cp "$validation_target/target" "$v/path"; else cp "$validation_target/path" "$v/path"; fi
        validation_status=NOT_CHECKED; validation_reason=parser_unavailable
        if command -v "$validation_shell" >/dev/null 2>&1 && command -v timeout >/dev/null 2>&1; then
            validation_safe=true
            # zsh always reads the system zshenv, even with -f.
            if [ "$validation_shell" = zsh ] && { [ -s /etc/zshenv ] || { [ -s /etc/zsh/zshenv ] && grep -Ev '^[[:space:]]*(#.*)?$' /etc/zsh/zshenv | grep -q .; }; }; then
                validation_safe=false; validation_reason=system_startup_hook
            fi
            if "$validation_safe"; then
                : >"$v/probe"
                if validation_native "$v/probe"; then
                    validation_exit=0
                    validation_native "$validation_target/body" || validation_exit=$?
                    case $validation_exit in
                        0) validation_status=PASSED; validation_reason=syntax ;;
                        126) validation_reason=parser_invocation ;;
                        127) if [ "$validation_shell" = fish ]; then validation_status=FAILED; validation_reason=syntax; else validation_reason=parser_invocation; fi ;;
                        124|137) validation_reason=parser_timeout ;;
                        *) validation_status=FAILED; validation_reason=syntax ;;
                    esac
                else validation_reason=parser_invocation; fi
            fi
        fi
        printf '%s' "$validation_status" >"$v/status"; printf '%s' "$validation_reason" >"$v/reason"
        printf '  Syntax check: %s — %s (%s)\n' "$(cat "$v/path")" "$validation_status" "$validation_reason" >&3
        if [ "$validation_status" = FAILED ]; then
            item=$owner
            effect syntax blocked "$(cat "$v/path")" 'Staged startup syntax is invalid. Correct this file and inspect again.'
            fail invalid_report
        fi
    done
}
validation_native() {
    case $validation_shell in
        bash) set -- bash --noprofile --norc -n "$1" ;;
        zsh) set -- zsh -f -n "$1" ;;
        fish) set -- fish --no-config --no-execute "$1" ;;
    esac
    env -u BASH_ENV -u ENV -u SHELLOPTS -u BASHOPTS -u ZDOTDIR HOME="$work/parser-home" timeout 5 "$@" </dev/null >/dev/null 2>&1
}
validation_manifest() {
    for v in "$work"/validation/*; do
        [ -d "$v" ] || continue
        validation_id=${v##*/}
        manifest_field validation "$validation_id" path "$(cat "$v/path")"
        manifest_field validation "$validation_id" reason "$(cat "$v/reason")"
        manifest_field validation "$validation_id" status "$(cat "$v/status")"
    done
}
