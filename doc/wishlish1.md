# Wishlist of features

## Embedded editor

Simple plain-text editor so that more complex commands can be prepared (or recalled) locally, before sending them to the server.

## Password entry

When entering sensitive text (e.g. passwords), add a dialog-based approach
as an alternative to typing or pasting.
The dialog should allow:
  - entering the text (shown only with toggle)
  - recalling from stored list of passwords
  - saving entered text as another stored list item

The application should delimit the actual process of sending the text to the server, so that we will know that sensitive data are handled and should be excluded from logging, data dumps and other possible escape vectors.

The dialog can be made "context sensitive", so that by matching some known terminal output characters preceding the current prompt, appropriate stored item can be pre-selected.

## Presentation mode

Display a separate window with a clone of the current ("master") terminal panel.
This window will scale font size; the source of term size is the master panel.

The goal is to be able to present the terminal content easily, while retaining ease of use of the normal interface. Therefore the presentation window will be inert, not sending any user input.

On the other hand, some presentation tools may be implemented as subfeatures:
  - transient screenshots (with ability to quickly switch between a screenshot and live screen)
  - display of special keystrokes (where invisible keystrokes, such as arrow keys, Ctrl-C etc. are briefly shown on-screen)
  - graphic annotation (e.g. using Swing glass pane or similar approach, allow simple painting over the contents of the screen)

## Automation

Simple approach: list of stored input sequences that are simply replayed.

Advanced version: functionality like `expect`.

## Tags

User will associate arbitrary number of tags (short strings) with each server profile or group.
These wil be displayed in "typical style", like small bordered rectangles with color background.

In application settings, user can predefine these tags along with their presentation configuration (e.g. color).

The purpose of tags will be:
  - quick filtering
  - alternative grouping

## Quick session preview

When there are multiple sessions active, user can temporarily switch to "preview" mode,
where the application window shows grid of small thumbnails of all sessions.

When user selects one of the thumbnails, that session is made active.
When preview mode is exited without selection, user returns to previously active session.
