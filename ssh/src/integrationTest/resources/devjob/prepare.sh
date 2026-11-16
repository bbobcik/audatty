test -n "$HISTFILE" && test -f "$HISTFILE" || exit 3
printf '%s\n' '{"kind":"COMPLETED","text":"agent-fixture"}'
pwd
