# A change is not saved

Audatty could not store a change, or refused it because something else changed first.

## Message

The message names the operation and says what to do, for example "The edit could not be saved" or "The configuration changed during review".

## Likely causes

| Message | Usual cause |
|---|---|
| The configuration changed | Another window saved a change while this one was open |
| The edit or the settings could not be saved | The `.audatty` folder cannot be written, or the disk is full |
| Restart Audatty to reload | The change may be stored, but Audatty could not show the result |
| An unused value could not be removed | The change is stored, and an old sensitive value is still in the vault |

## Checks

1. If the configuration changed, close the window, open it again and check the current values before you repeat the change.
2. If the message asks for a restart, close Audatty and start it again.
   Then check whether your change is there.
3. If a file could not be written, check the free space of the disk.
4. Check that your account can write to the `.audatty` folder in your home folder.
5. Look for the reason code in the application log, see {topic:trouble.log}.

## When to contact the administrator

- The folder is managed and you cannot write to it.
- The settings file is damaged and you have no copy.

## Related topics

- {topic:ref.storage}
- {topic:trouble.log}
- {topic:trouble.startup}
