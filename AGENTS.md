Write it once: shared logic and UI go in one common component, never copied.
Delete nothing without asking the user once first.

# UI/UX rules

These rules apply to every screen of the app. When a rule cannot be met, tell the user before shipping.

## Color

- Use only three colors: #333333 (background), #666666 (fills and lines) and #F3F3F3 (text and symbols). No other color, including pure black, pure white, red or blue.
- Two exceptions only: the capture flash may be #FFFFFF, and colors inside the user's own content (photos, drawings, color swatches in the image editor) stay as they are.
- Show "off" or secondary states by symbol shape or text size, never by a different color.
- No transparency, shadows or gradients. Bars over photos and videos use the solid background color.

## Text and symbols

- Use the Noto Sans font.
- Build screens from symbols (icons), not text. Where text is unavoidable, tell the user.
- Do not put a text label on a symbol. Where a symbol alone does not make its meaning clear, propose options and let the user choose.
- Put every persistent setting (a value that stays the same across sessions) in temperatio, and nowhere else. Values the user changes often while using a screen, such as playback speed or shuffle, stay on that screen.
- English only and dark theme only. Do not offer settings to change the language or theme.
- Show date and time as YYYY-MM-DD HH:MM:SS (24-hour, one half-width space).

## Shape and layout

- Center content both vertically and horizontally, always.
- No fixed top bar. Put screen actions in a thin row; going back uses the device's back gesture.
- No heading areas anywhere in the app. Separate groups with the shared divider component.
- Round the corners of every rectangular frame.
- Toggles, the selected mode and the bottom buttons share one pill shape.
- Show a control only when it is needed, at the moment it is needed. Do not keep controls on screen for occasional actions.
- One launcher icon only, as an adaptive icon.

## Behavior

- Silent everywhere: no sounds, vibration, ripples or focus frames on tap. Do not announce successful saves; report only failures.
- On capture, flash the whole screen white (#FFFFFF) so the user knows the shot was taken. No sound.
- The same kind of content always uses the same screen and the same gestures, whichever tab or list it is opened from. Build one viewer per content type (one image viewer, one video player, one audio player, one document viewer) and reuse it everywhere.
- The play button shows ∥ while playing and ▶ while stopped.
- Screens do not distinguish where data is stored. Internally, media goes to B2 and documents go to GitHub.
- No authentication inside the app (no fingerprint lock or similar). Do not add one.
- Always save the playback position, with no setting for it. Show a progress line up to the last position in lists, and a "continue" entry at the top of the folder.
