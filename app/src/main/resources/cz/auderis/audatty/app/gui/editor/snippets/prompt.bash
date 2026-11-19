#~# audatty-snippet: color-prompt
#~# name: Apply Color Prompt Preset
#~# description: Set a truecolor preset for the interactive prompt.
#~# template-type: none
# Bash prompt for the current shell with truecolor identity and directory segments.
if [[ $- == *i* ]]; then
    PS1='\[\e[38;2;71;174;139m\]\u@\h\[\e[0m\] \[\e[38;2;100;156;237m\]\w\[\e[0m\] \$ '
fi
