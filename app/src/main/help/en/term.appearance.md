# Fonts, colors and per-display appearance

Change how terminals look for all sessions, a group, one server or one screen.

## When to use it

Terminals that look alike invite commands on the wrong server, and one font size does not suit every screen.

Change the appearance to:

- give risky or important servers their own color,
- make text larger and easier to read,
- use another size on an external monitor than on the laptop.

![](img/screens/settings-appearance.png)

## Before you start

Decide the scope: the application in {menu:application.preferences}, or the **Appearance** page of a group or profile.

## Steps

1. Open the **Appearance** page at that scope.
2. Choose the font, size, cursor or rendering.
   The preview shows the result.
3. For a group or profile, set a **border** or **tint** color to recognize it.
4. Save the settings.
   Open terminals change.
5. On Windows, to give one screen its own appearance, select **Display Appearance…** and **Save current**.
6. Save the parent window.

## Result

Blank values inherit from the scope above.
A display appearance wins over the ordinary appearance of the same scope.
**Remember position** brings the main window back to its place on that screen.

The font defaults to DejaVu Sans Mono in 14 points.
The terminal uses the dark color scheme by default.

## If it fails

- **A saved font is missing.** The bundled font is used until you choose an installed fixed-width font.
- **Display Appearance cannot identify the screen.** Reconnect the screen, or use the ordinary settings.

## Related topics

- {topic:settings.appearance}
- {topic:conn.environment}
- {topic:conn.inheritance}
