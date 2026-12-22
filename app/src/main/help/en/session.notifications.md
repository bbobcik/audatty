# Notify Me and notification policy

Ask Audatty to alert you once when a session in the background has something new.

## When to use it

A long task finishes while you do something else.
Watching it wastes time, and forgetting it delays the next step.

Ask to be notified when you wait for:

- a build, an update or a backup to report its result,
- a quiet log to show new lines,
- a program on the server that sends its own notification.

## Before you start

Open the session that you want to watch.

## Steps

1. Choose {menu:session.notify}, or select the bell button in the session header.
2. Switch to other work.
3. When the alert appears, open the session.
   The mark disappears after you type in it or keep it in front for the badge duration.

## Result

The alert comes when the server sends a notification, or when new output appears after a quiet period.

The defaults are:

| Setting | Default |
|---|---|
| **Trigger** | Either trigger |
| **Terminal activity** | Changed content |
| **Silence before alert (seconds)** | 30 |
| **Badge duration (seconds)** | 15 |
| **Flash taskbar**, **Mark session in Connections** | On |
| **Notification sound** | None |

Set defaults on the **Notifications** page of {menu:application.preferences}.
A profile, group or tag can override them, and {menu:session.settings} overrides them for one open session.
**Use Inherited Policy** removes an override.

## If it fails

- **The taskbar does not flash.** Look for the marked session in Connections.
- **No alert comes.** **Notify Me** gives one alert, so choose it again for the next one.

## Related topics

- {topic:session.settings}
- {topic:conn.tags}
