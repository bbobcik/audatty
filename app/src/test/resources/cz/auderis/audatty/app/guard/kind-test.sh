# A harmless kind of change for the script cases: one file in /tmp.
kind_check() {
    if [ -e /tmp/guard-test/invalid ]; then
        reason=GUARD_BASELINE_INVALID
        message="the test state is marked invalid"
        return 1
    fi
}
kind_save() { cp /tmp/guard-test/config "$dir/before/config"; }
kind_reject() { cp /tmp/guard-test/config "$dir/rejected/config"; }
kind_restore() { [ ! -e /tmp/guard-test/failing ] && cp "$dir/before/config" /tmp/guard-test/config; }
kind_load() { true; }
kind_notes() { true; }
