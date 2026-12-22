# Audatty does not start or the profile is in use

Audatty runs one instance for each profile folder.

## Message

A message says that the profile is already in use, or Audatty closes at startup.

## Likely causes

- Audatty is already running, possibly with its window on a disconnected screen.
- The `.audatty` folder cannot be written.
- The settings file is damaged.

## Checks

1. Look for Audatty in the taskbar or the Task Manager, and use that instance.
2. If its window cannot be seen, press `Ctrl+Shift+F12` while it has the keyboard.
3. Check that you can write to the `.audatty` folder in your home folder.
4. Read the newest file in its `logs` folder.

## When to contact the administrator

- The folder is managed and you cannot write to it.
- The settings file is damaged and you have no copy.

## Related topics

- {topic:ref.storage}
- {topic:trouble.log}
