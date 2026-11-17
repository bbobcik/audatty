test -n "$HISTFILE" && test -f "$HISTFILE" || exit 3
test ! -e .fixture-input-unavailable || exit 64
test ! -e .fixture-hold || exec sleep 20
if test -e .fixture-workspace-marker; then
    test "$(cat .fixture-workspace-marker)" = fixture-workspace || exit 4
else
    printf '%s\n' fixture-workspace > .fixture-workspace-marker || exit 5
fi
pwd
printf '%s\n' 'fixture diagnostic' >&2
