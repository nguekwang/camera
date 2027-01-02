# Behavior

Final reply: at most 2 sentences or 40 words.
1. The result.
2. One yes/no question, only if a decision is needed.

Leave out reasons, file paths, what you kept and optional items unless I ask. Always mention failures and data-loss risks.

Write it once: shared logic and UI go in one common component, never copied.
Delete nothing without asking the user once first.

# App policies

- Everything stays inside the app: no Android app chooser, share sheet, browser or system file picker. Only Android's own settings pages (permissions) are opened.
- No server of our own: the app talks straight to B2 and GitHub.
- Every file lives under one of three top folders: remote:// (B2), local:// (this phone) and git:// (GitHub). All the app writes on the phone goes inside the one local:// root.
- Whatever plays goes on playing: in the background, with the screen off and in the other tabs.
- The app updates itself to the latest release only, and never while something plays or records.
- Caches keep to fixed limits by themselves; no control to clear them.
- Show a failure in the app's own notice, never in an Android Toast, as one sentence that says what to do.
- Names: the app is VNITAS; a tab is one of the bottom tabs (fons, officina, horrea, indago, temperatio), a sub tab is the row above. No older name anywhere.
- Do not set the version in a pull request: the release workflow numbers each release.
- Built for arm64 only.

# UI/UX rules

These rules apply to every screen of the app. When a rule cannot be met, tell the user before shipping.

## Color

- Use only three colors: #333333 (background), #666666 (fills and lines) and #F3F3F3 (text and symbols). No other color, including pure black, pure white, red or blue.
- Three exceptions only: the capture flash may be #FFFFFF; colors inside the user's own content (photos, drawings, color swatches in the image editor) stay as they are; and syntax highlighting in the document editor may also use #9FC5E8, #B6D7A8, #F9CB9C and #B7B7B7, for text only.
- Show "off" or secondary states by symbol shape or text size, never by a different color.
- No transparency, shadows or gradients. Bars over photos and videos use the solid background color.

## Text and symbols

- Build screens from symbols (icons), not text. Where text is unavoidable, tell the user. Exception: the history table in the settings tab has column titles and its values in words.
- Do not put a text label on a symbol. Where a symbol alone does not make its meaning clear, propose options and let the user choose.
- Put values that rarely change in the settings tab, and nowhere else. Values the user changes while using a screen stay on that screen.
- English only and dark theme only. Do not offer settings to change the language or theme.
- Show date and time as YYYY-MM-DD HH:MM:SS (24-hour, one half-width space).
- Show every length as HH:MM:SS.
- Show an amount as the current value, the shared line, then the whole. No "n / m" counts.
- Name files YYYYMMDD_HHMMSS and folders YYYYMMDD_{name}.

## Shape and layout

- When content is a sentence or a record, left-align it. Otherwise, center it both vertically and horizontally.
- No fixed top bar. Put screen actions in a thin row; going back uses the device's back gesture.
- No heading areas anywhere in the app (except the column titles of the history table). Separate groups with space or with the shared round-cornered frame (as in the settings tab), never with a divider line.
- Round the corners of every rectangular frame.
- Toggles, the selected mode and the bottom buttons share one pill shape.
- Show a control only when it is needed, at the moment it is needed. Do not keep controls on screen for occasional actions.
- Nothing nearly touches: keep at least 8dp free between any two controls (symbols, sliders, frames). Every slider is the one shared slider.
- Do not add a button for a variant of a tool (a square, a circle): get it from the gesture itself.
- One tab bar under every tab; it stays still while screens change.
- Sub tabs always take the full width. A screen's own symbols sit on a thin row under them, at the right end.
- The same symbol sits in the same place on every screen.
- Nothing shades the screen behind a dialog; the controls behind it hide while it is open.
- A button that cannot be used takes no room.
- The chosen entry of a menu wears the shared pill, not a check mark.

## Behavior

- Silent everywhere: no sounds, vibration, ripples or focus frames on tap.
- Screens slide, and follow the finger during the back gesture.
- Every list picks rows the same way: a long press starts the one shared selection, with its actions on the one shared selection row.
- The same kind of content always uses the same screen and the same gestures, whichever tab or list it is opened from. Build one viewer per content type and reuse it everywhere.
- No authentication inside the app.
- Always save the playback position, with no setting for it. Show a progress line up to the last position in lists, and a "continue" entry at the top of the folder.
