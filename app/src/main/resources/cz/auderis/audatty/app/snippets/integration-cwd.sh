# Report the shell's own host and directory as a file URI, with pathname bytes percent-encoded.
__audatty_dir_host=$(command hostname -f 2>/dev/null || command hostname 2>/dev/null)
__audatty_report_directory() {
    local LC_ALL=C
    local cwd=$PWD result= byte octet index
    case "$__audatty_dir_host" in
        *[!a-zA-Z0-9.-]*) return 0 ;;
    esac
    for ((index = 0; index < ${#cwd}; index++)); do
        byte=${cwd:$index:1}
        case "$byte" in
            [a-zA-Z0-9._~/-]) result+="$byte" ;;
            *) printf -v octet '%%%02X' "'$byte"; result+="$octet" ;;
        esac
    done
    printf '\033]7;file://%s%s\007' "$__audatty_dir_host" "$result"
}
