#!/bin/sh
# Cases for the safety net scripts. Run as root in a disposable Linux container only:
#   sh guard-cases.sh SCRIPT-DIR KIND-FILE [CASE...]
# Without systemd, a stand-in rc-service makes the scripts take the setsid path.
scripts=$1
kindfile=$2
shift 2
[ "$(id -u)" -eq 0 ] || { echo "root is needed"; exit 2; }
work=/tmp/guard-test
base=/var/lib/audatty-guard
mkdir -p $work && chmod 755 $work
for part in "$scripts/restore-common.sh" "$kindfile" "$scripts/runner.sh" "$scripts/arm.sh"; do
    tr -d "\015" < "$part"
done > $work/guard.sh
if [ ! -d /run/systemd/system ] && ! command -v rc-service > /dev/null 2>&1; then
    printf "#!/bin/sh\nexit 0\n" > /usr/local/bin/rc-service
    chmod 755 /usr/local/bin/rc-service
fi
id ops > /dev/null 2>&1 || adduser -D ops 2> /dev/null || useradd ops

failures=0
check() {
    if eval "$2"; then echo "PASS $1"; else echo "FAIL $1"; failures=$((failures + 1)); fi
}
new_id() { od -An -N16 -tx1 /dev/urandom | tr -d " \012"; }
arm() { # SECONDS [ID]
    last=${2:-$(new_id)}
    sh $work/guard.sh arm "$last" test "$1" ops > $work/arm.log 2>&1
}
state() { cut -d";" -f3 "$base/$last/status"; }
reason() { cut -d";" -f4 "$base/$last/status"; }
reset() {
    rm -rf $base $work/failing $work/invalid
    echo good > $work/config
}
runner_pid() {
    for process in /proc/[0-9]*; do
        if tr "\000" " " < $process/cmdline 2> /dev/null | grep -q "guard.sh run $base/$last "; then
            echo ${process#/proc/}
            return
        fi
    done
}
keep() { su ops -c "mv -T $base/$last/link/pending $base/$last/link/kept" 2> /dev/null; }

case_missed() {
    reset
    check "starts" "arm 3"
    check "armed" "[ \"\$(state)\" = armed ]"
    echo bad > $work/config
    sleep 5
    check "restored at the deadline" "[ \"\$(state)\" = restored ] && grep -qx good $work/config"
    check "keeps the rejected file" "grep -qx bad $base/$last/rejected/config"
    check "cannot keep afterwards" "! keep"
}

case_kept() {
    reset
    arm 3
    echo better > $work/config
    check "login account keeps without root" "keep"
    check "login account cannot read the snapshot" "! su ops -c \"cat $base/$last/before/config\" 2>/dev/null"
    check "login account can read the status" "su ops -c \"cat $base/$last/status\" >/dev/null"
    sleep 5
    check "change stays" "grep -qx better $work/config && [ \"\$(state)\" = kept ]"
}

case_restore_now() {
    reset
    arm 60
    echo bad > $work/config
    su ops -c "mv -T $base/$last/link/pending $base/$last/link/restore"
    sleep 3
    check "restored before the deadline" "[ \"\$(state)\" = restored ] && grep -qx good $work/config"
    check "the hand restore works" "echo bad > $work/config && sh $base/$last/restore.sh > /dev/null && grep -qx good $work/config"
}

case_restarted() {
    reset
    arm 6
    echo bad > $work/config
    pid=$(runner_pid)
    kill -9 "$pid"
    sleep 2
    if [ ! -d /run/systemd/system ]; then
        setsid sh $base/$last/run/guard.sh run $base/$last < /dev/null > /dev/null 2>&1 &
        sleep 1
    fi
    check "a new runner took over" "[ -n \"\$(runner_pid)\" ] && [ \"\$(runner_pid)\" != $pid ]"
    sleep 5
    check "restored at the first deadline" "[ \"\$(state)\" = restored ] && grep -qx good $work/config"
}

case_failing() {
    reset
    arm 3
    echo bad > $work/config
    touch $work/failing
    sleep 5
    check "reports a failed restore" "[ \"\$(state)\" = failed ] && [ \"\$(reason)\" = GUARD_RESTORE_FAILED ]"
}

case_refusals() {
    reset
    touch $work/invalid
    check "refuses an unusable state" "! arm 30 && [ \"\$(reason)\" = GUARD_BASELINE_INVALID ]"
    reset
    arm 30
    first=$last
    check "refuses a second safety net" "! arm 30 && [ \"\$(reason)\" = GUARD_ALREADY_ACTIVE ]"
    check "the first one still counts" "[ \"\$(cat $base/active)\" = $first ] && grep -q \";armed;\" $base/$first/status"
    check "refuses a reused command and leaves it alone" "! arm 30 $first && grep -q \";armed;\" $base/$first/status"
    last=$first
    su ops -c "mv -T $base/$first/link/pending $base/$first/link/kept"
    sleep 2
    check "starts again after a kept change" "arm 30"
    second=$last
    kill "$(runner_pid)"
    sed -i "s/;[^;]*$/;00000000-0000-0000-0000-000000000000/" $base/$second/status
    check "a countdown of an earlier boot does not block" "arm 30"
}

case_hostile() {
    for variant in restoring-file restoring-dir restoring-dangling kept-file kept-dir kept-dangling pending-dir empty; do
        reset
        echo secret > $work/outside
        mkdir -p $work/outside-dir && echo secret > $work/outside-dir/file
        arm 3
        echo bad > $work/config
        link=$base/$last/link
        case $variant in
            restoring-file) su ops -c "ln -s $work/outside $link/restoring" ;;
            restoring-dir) su ops -c "ln -s $work/outside-dir $link/restoring" ;;
            restoring-dangling) su ops -c "ln -s $work/missing $link/restoring" ;;
            kept-file) su ops -c "ln -s $work/outside $link/kept" ;;
            kept-dir) su ops -c "ln -s $work/outside-dir $link/kept" ;;
            kept-dangling) su ops -c "ln -s $work/missing $link/kept" ;;
            pending-dir) su ops -c "rm $link/pending && mkdir $link/pending" ;;
            empty) su ops -c "rm $link/pending" ;;
        esac
        sleep 5
        case $variant in
            kept-*) check "$variant counts as kept" "[ \"\$(state)\" = kept ]" ;;
            *) check "$variant restores" "[ \"\$(state)\" = restored ] && grep -qx good $work/config" ;;
        esac
        check "$variant changes nothing outside" \
            "grep -qx secret $work/outside && grep -qx secret $work/outside-dir/file && [ \$(ls $work/outside-dir | wc -l) -eq 1 ] && [ ! -e $work/missing ]"
    done
}

case_cleanup() {
    reset
    for round in 1 2 3 4 5 6; do
        arm 60
        keep
        sleep 2
    done
    check "keeps three finished folders and the new one" "[ \$(ls $base | grep -c \"^[0-9a-f]\\{32\\}\$\") -eq 4 ]"
}

case_race() {
    both=0
    none=0
    round=0
    mkdir -p $work/race
    while [ $round -lt 300 ]; do
        : > $work/race/pending
        mv -T $work/race/pending $work/race/kept 2> /dev/null & first=$!
        mv -T $work/race/pending $work/race/restoring 2> /dev/null & second=$!
        wait $first $second
        winners=0
        [ -e $work/race/kept ] && winners=$((winners + 1))
        [ -e $work/race/restoring ] && winners=$((winners + 1))
        [ $winners -eq 2 ] && both=$((both + 1))
        [ $winners -eq 0 ] && none=$((none + 1))
        rm -f $work/race/kept $work/race/restoring $work/race/pending
        round=$((round + 1))
    done
    check "one winner in 300 races" "[ $both -eq 0 ] && [ $none -eq 0 ]"
}

if [ $# -eq 0 ]; then set -- missed kept restore_now restarted failing refusals hostile cleanup race; fi
for name in "$@"; do
    echo "-- $name"
    "case_$name"
done
echo "failures=$failures"
[ $failures -eq 0 ]
