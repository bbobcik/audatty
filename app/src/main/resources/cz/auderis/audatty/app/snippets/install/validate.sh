# Parse copies only. Never source the account's startup files during inspection.
validate_staged() {
    mkdir "$work/validation"
    validation_index=0
    for validation_target in "$work"/targets/*; do
        [ -d "$validation_target" ] || continue
        owner=$(head -n 1 "$validation_target/owners")
        validation_shell=$(cat "$work/$owner/shell")
        [ "$(cat "$work/$owner/preset/kind")" = block ] || continue
        case $validation_shell in bash|zsh|fish) ;; *) continue ;; esac
        validation_index=$((validation_index + 1))
        v=$work/validation/v$validation_index; mkdir "$v"
        cp "$validation_target/path" "$v/path"
        validation_status=NOT_CHECKED; validation_reason=parser_unavailable
        if command -v "$validation_shell" >/dev/null 2>&1 && command -v timeout >/dev/null 2>&1; then
            validation_status=PASSED; validation_reason=syntax
            validation_exit=0
            case $validation_shell in
                bash) env -u BASH_ENV -u ENV -u SHELLOPTS -u BASHOPTS timeout 5 bash --noprofile --norc -n "$validation_target/body" </dev/null >/dev/null 2>&1 || validation_exit=$? ;;
                zsh)
                    # zsh always reads the system zshenv, even with -f. Do not execute an unknown system hook.
                    if { [ ! -s /etc/zsh/zshenv ] || ! grep -Ev '^[[:space:]]*(#.*)?$' /etc/zsh/zshenv | grep -q .; } && [ ! -s /etc/zshenv ]; then
                        env -u ENV -u ZDOTDIR timeout 5 zsh -f -n "$validation_target/body" </dev/null >/dev/null 2>&1 || validation_exit=$?
                    else validation_status=NOT_CHECKED; validation_reason=system_startup_hook; fi ;;
                fish) env -u ENV timeout 5 fish --no-config --no-execute "$validation_target/body" </dev/null >/dev/null 2>&1 || validation_exit=$? ;;
            esac
            case $validation_exit in 0) ;; 2|127) validation_status=NOT_CHECKED; validation_reason=parser_invocation ;; 124|137) validation_status=NOT_CHECKED; validation_reason=parser_timeout ;; *) validation_status=FAILED; validation_reason=syntax ;; esac
            # Bash returns 2 for syntax errors; the known parser mode above is supported.
            if [ "$validation_shell" = bash ] && [ "$validation_exit" = 2 ]; then validation_status=FAILED; validation_reason=syntax; fi
        fi
        printf '%s' "$validation_status" >"$v/status"; printf '%s' "$validation_reason" >"$v/reason"
        [ "$validation_status" != FAILED ] || fail invalid_report
    done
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
