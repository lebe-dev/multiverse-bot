# Proposal

## Why

When sharing a downloaded video from the Android share sheet, Multiverse attaches the media title, post description, and source link as the shared caption. Users often want to share a video with only the source link (dropping verbose titles and descriptions) or strip emojis from the caption text without changing global settings.

## What Changes

- Add two per-share toggles to the Android share sheet (`ShareReceiverActivity`), both defaulting to off every time the sheet opens:
  - A toggle to remove the title and description from the shared caption while keeping the source link.
  - A separate toggle to strip emojis from the shared title and description text while keeping the source link intact.
- Disable the emoji-removal toggle while the title/description removal toggle is enabled.
- Update share caption formatting and share intent assembly (`ShareCaption.kt` and `ShareReceiverActivity.kt`) so both `Intent.EXTRA_TEXT` and `Intent.EXTRA_SUBJECT` reflect the selected toggles.
- Keep Library sharing and persistent Settings unchanged.

## Capabilities

### New Capabilities
- `android/share-caption`: Controls how the Android share sheet formats captions (`Intent.EXTRA_TEXT` and `Intent.EXTRA_SUBJECT`) before handing downloaded media to the system share chooser, including per-share toggles to omit title/description text and to strip emojis.

### Modified Capabilities
<!-- None - no existing specs are modified. -->

## Impact

- Affected Android module: `android/app` (`ShareReceiverActivity.kt`, `ShareCaption.kt`, `res/values/strings.xml`, and share unit/UI tests).
- No changes to `:core:domain`, `:core:datastore`, `:feature:library`, `:feature:settings`, or the Go backend.
- No new third-party dependencies.
