# Tasks

## 1. Emoji Stripping and Caption Formatting

- [ ] 1.1 Create `EmojiStripper.kt` in `android/app/src/main/kotlin/ru/tinyops/android/multiverse/share/` implementing `stripEmojis(text: String): String` (handling standard emojis, ZWJ chains, skin-tone modifiers, regional indicator flags, subdivision flag tag sequences, keycap sequences, variation selectors, and whitespace normalization) and add `EmojiStripperTest.kt` verifying emoji removal and preservation of Cyrillic, Latin, digits, punctuation, and multi-line text via `cd android && ./gradlew :app:testDebugUnitTest --tests "*.EmojiStripperTest"`
- [ ] 1.2 Extend `ShareCaption.kt` with `ShareCaptionOptions(removeTitle, removeEmojis)`, update `shareCaption(items, options)`, and add `shareSubject(items, options)`; expand `ShareCaptionTest.kt` to cover default formatting, title/description removal keeping source URL, blank source URL, emoji removal on title/description while preserving source URL, emoji-only titles, and deduplication after emoji removal, and verify via `cd android && ./gradlew :app:testDebugUnitTest --tests "*.ShareCaptionTest"`

## 2. Android Share Sheet Toggles and Intent Wiring

- [ ] 2.1 Add string resources for the "Remove title" and "Remove emojis" toggles and hints to `android/app/src/main/res/values/strings.xml` and verify resource compilation via `cd android && ./gradlew :app:compileDebugKotlin`
- [ ] 2.2 Update `ShareReceiverActivity.kt` to add ephemeral `removeTitle` and `removeEmojis` state (defaulting to false and resetting in `LaunchedEffect(sharedText)`), render both `Switch` rows in `SharePhase.Ready` with the emoji toggle disabled while `removeTitle` is enabled, keep the sheet scrollable on small screens, and pass `ShareCaptionOptions` into `openChooser` for `Intent.EXTRA_TEXT` and `Intent.EXTRA_SUBJECT`; add Robolectric Compose UI and intent tests in `android/app/src/test/kotlin/ru/tinyops/android/multiverse/share/` verifying default toggle states, disablement when `removeTitle` is active, reset on new shared text, and resulting share intent extras, and run `cd android && ./gradlew :app:testDebugUnitTest --tests "*.share.*"`

## 3. Integration Verification

- [ ] 3.1 Run `just lint-android` and `just test-android` and verify all linters (ktlint, detekt, Android lint) and unit tests pass with zero errors
