# Design

## Context

See `proposal.md` for motivation and scope. Currently, `ShareReceiverActivity.kt` hosts a Compose `ModalBottomSheet` (`ShareSheetHost`) with two options (`MuteRow` as an ephemeral `Switch` and `DeleteAfterShareRow` as a persisted `Checkbox`). When the user taps "Download and share", `openChooser` builds the share `Intent` via `MediaShareIntentFactory.create(items, includeCaption = false)`, conditionally attaches `Intent.EXTRA_TEXT` using `shareCaption(items)` when `settings.current().includeCaptionOnShare` is true, and unconditionally attaches `Intent.EXTRA_SUBJECT` from `items.firstOrNull()?.title?.trim()`.

The `android/app` module compiles against `compileSdk = 35` / `minSdk = 35` with `JavaVersion.VERSION_17`, and runs JVM unit tests plus Robolectric Compose UI tests via `just test-android`.

## Goals / Non-Goals

**Goals:**
- Support per-share caption formatting options (`removeTitle` and `removeEmojis`) in `ShareReceiverActivity` with both defaulting to off and resetting whenever a new shared link is loaded.
- Keep caption formatting, subject formatting, and emoji stripping as pure, deterministic Kotlin functions with thorough JVM unit tests.
- Keep the share sheet UI responsive and verifiable with Compose UI tests.

**Non-Goals:**
- Persisting either toggle in `AppSettings` or DataStore.
- Modifying `MediaSharer`, Library sharing (`LibraryRoute`), Settings UI, or backup/transfer schemas.
- Adding third-party emoji libraries.

## Decisions

### 1. Caption and subject formatting contract in `ShareCaption.kt`
Introduce a data class `ShareCaptionOptions(val removeTitle: Boolean = false, val removeEmojis: Boolean = false)` in `ru.tinyops.android.multiverse.share`:
- `shareCaption(items: List<DownloadedMedia>, options: ShareCaptionOptions = ShareCaptionOptions()): String?`
  - When `options.removeTitle` is true: emit only `media.sourceUrl.trim().ifEmpty { null }`.
  - When `options.removeTitle` is false: transform `media.title` and `media.description` with `stripEmojis(...)` if `options.removeEmojis` is true, then trim, filter non-blank, deduplicate (preserving order), and join with `"\n\n"`. `media.sourceUrl` is trimmed without emoji stripping so URLs are never altered.
- `shareSubject(items: List<DownloadedMedia>, options: ShareCaptionOptions = ShareCaptionOptions()): String?`
  - When `options.removeTitle` is true: return `null`.
  - Otherwise: take `items.firstOrNull()?.title`, apply `stripEmojis(...)` if `options.removeEmojis` is true, trim, and return `null` if empty.
- `openChooser` in `ShareReceiverActivity.kt` calls `shareCaption(items, options)` (when `includeCaption` is true) for `Intent.EXTRA_TEXT` and `shareSubject(items, options)` for `Intent.EXTRA_SUBJECT`.

**Alternatives considered:**
- *Passing options through `MediaShareIntentFactory` in `:feature:library`*: Rejected because Library sharing is explicitly out of scope and `ShareReceiverActivity` already builds its own `EXTRA_TEXT` / `EXTRA_SUBJECT` on top of `sharer.create(items, includeCaption = false)`.
- *Hiding the toggles when `includeCaptionOnShare` is false in Settings*: Rejected to keep the share sheet layout predictable; `EXTRA_TEXT` remains omitted when `includeCaptionOnShare` is false, while `EXTRA_SUBJECT` still respects both toggles.

### 2. Pure Kotlin Unicode emoji stripper (`stripEmojis`)
Implement a dedicated code-point scanner in `android/app/src/main/kotlin/ru/tinyops/android/multiverse/share/EmojiStripper.kt` (no external dependencies) that walks Unicode code points and removes emoji clusters:
- Keycap sequences: `[0-9#*]` followed by optional `U+FE0F` and `U+20E3` (so standalone digits, `#`, and `*` are never removed).
- Regional indicator pairs (`U+1F1E6..U+1F1FF` pairs for country flags).
- Subdivision flag tag sequences (`U+1F3F4` followed by `U+E0020..U+E007E` and terminating `U+E007F`).
- Base emoji code points across standard Unicode emoji blocks (Emoticons `U+1F600..U+1F64F`, Misc Symbols and Pictographs `U+1F300..U+1F5FF`, Transport and Map `U+1F680..U+1F6FF`, Supplemental Symbols and Pictographs `U+1F900..U+1F9FF`, Symbols and Pictographs Extended-A `U+1FA70..U+1FAFF`, Dingbats `U+2700..U+27BF`, Misc Symbols `U+2600..U+26FF`, and single-code-point emoji symbols such as watch/hourglass/media controls/mahjong/joker/enclosed alphanumeric emoji), plus text-default emoji symbols (`U+00A9`, `U+00AE`, `U+203C`, `U+2049`, `U+2122`, `U+2139`, `U+2194..U+2199`, `U+21A9..U+21AA`, `U+231A..U+231B`, `U+2328`, `U+23CF`, `U+23E9..U+23F3`, `U+23F8..U+23FA`, `U+24C2`, `U+25AA..U+25AB`, `U+25B6`, `U+25C0`, `U+25FB..U+25FE`, `U+2934..U+2935`, `U+2B05..U+2B07`, `U+2B1B..U+2B1C`, `U+2B50`, `U+2B55`, `U+3030`, `U+303D`, `U+3297`, `U+3299`) when pictographic or followed by `U+FE0F`.
- Trailing emoji modifiers and joiners attached to any matched emoji cluster: skin-tone modifiers (`U+1F3FB..U+1F3FF`), variation selectors (`U+FE0E`, `U+FE0F`), and Zero-Width Joiner (`U+200D`) followed by another emoji component (handling chained ZWJ sequences like family/profession emojis).
- Whitespace normalization after stripping: for each line, collapse runs of spaces/tabs (`[ \t]+`) to a single space and trim horizontal spaces; trim leading/trailing blank lines and collapse 3+ consecutive newlines to `\n\n`.

**Alternatives considered:**
- *`java.lang.Character.isEmoji`*: Unavailable on Java 17 (introduced in Java 21).
- *`android.icu.lang.UCharacter`*: Requires Android runtime (Robolectric) for every test and still requires custom grapheme/ZWJ/keycap handling.
- *Adding `emoji-java` or `icu4j`*: Unnecessary APK size and dependency overhead for a focused text filter.

### 3. Share sheet UI and ephemeral state in `ShareReceiverActivity.kt`
- Add `var removeTitle by remember { mutableStateOf(false) }` and `var removeEmojis by remember { mutableStateOf(false) }` in `ShareSheetHost`.
- Reset both (`removeTitle = false`, `removeEmojis = false`, alongside `muted = false` if appropriate - keeping `muted` behavior intact and explicitly resetting the two new flags) inside `LaunchedEffect(sharedText)` so `onNewIntent` starts fresh.
- Snapshot `ShareCaptionOptions(removeTitle = removeTitle, removeEmojis = removeEmojis)` at the start of `shareFile()` before the coroutine downloads the file.
- Render two Material 3 `Switch` rows in `SharePhase.Ready` (using a shared reusable toggle row composable alongside `MuteRow` to avoid duplication):
  - "Remove title" (subtitle: "Keep only the link when sharing")
  - "Remove emojis" (subtitle: "Strip emojis from the caption"; disabled when `removeTitle` is true, with muted text/icon tint and non-clickable row when disabled)
- Keep `removeEmojis` remembered state if the user toggles `removeTitle` on and back off within the same share session, while rendering it disabled and ignoring it during formatting whenever `removeTitle` is true.
- Expose stable `testTag` constants on the toggle rows/switches so Compose UI tests can assert default state, disabled state, and reset behavior cleanly.

## Risks / Trade-offs

- [Unicode emoji coverage drift] -> Newer Unicode versions add code points to `U+1FA70..U+1FAFF` and adjacent ranges; covering the full Supplemental and Extended-A blocks (`U+1F300..U+1FAFF`) future-proofs most upcoming emoji additions while unit tests guard against false positives on Cyrillic, Latin, digits, and punctuation.
- [Bottom sheet vertical height on small screens] -> Adding two switch rows increases the sheet height in `SharePhase.Ready`. Using compact spacing and wrapping the sheet body with `verticalScroll(rememberScrollState())` ensures action buttons remain reachable on compact viewports or large font scales.
- [User toggles "Remove title" after turning on "Remove emojis"] -> Disabling (rather than clearing) the emoji toggle makes the precedence immediately visible and avoids surprising loss of state if the user turns "Remove title" back off; formatting ignores `removeEmojis` whenever `removeTitle` is true.
