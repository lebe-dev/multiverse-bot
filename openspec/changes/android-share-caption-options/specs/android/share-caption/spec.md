# Spec Delta

## Purpose

Defines how the Android share sheet lets users adjust the shared video caption before handing downloaded media to the system share chooser, including per-share toggles to drop title/description text or strip emojis.

## ADDED Requirements

### Requirement: Share sheet offers per-share caption toggles
The Android share sheet SHALL provide two toggles while ready to act on a supported link: one to remove the title and description from the shared caption, and one to remove emojis from the title and description. Both toggles MUST default to off whenever the share sheet opens or receives a new shared link, and their values MUST NOT persist to app settings.

#### Scenario: Toggles default to off when the share sheet opens
- **WHEN** a user shares a supported video link to the Android app
- **THEN** the share sheet displays both the remove-title toggle and the remove-emojis toggle in the off state

#### Scenario: Toggles reset when a new link arrives
- **WHEN** a user turns on either caption toggle and the share sheet subsequently receives a new shared link
- **THEN** both caption toggles reset to the off state

#### Scenario: Toggle state does not persist across sessions
- **WHEN** a user turns on either caption toggle, completes or closes the share sheet, and later shares another link
- **THEN** both caption toggles start in the off state

### Requirement: Emoji toggle is disabled while title removal is active
The Android share sheet MUST disable the remove-emojis toggle whenever the remove-title toggle is turned on, and MUST re-enable it when the remove-title toggle is turned off.

#### Scenario: Turning on title removal disables emoji removal
- **WHEN** the user turns on the remove-title toggle
- **THEN** the remove-emojis toggle becomes disabled and cannot be toggled

#### Scenario: Turning off title removal re-enables emoji removal
- **WHEN** the remove-title toggle is turned back off
- **THEN** the remove-emojis toggle becomes enabled again

### Requirement: Remove title and description while keeping source link
When the remove-title toggle is enabled during "Download and share", the system SHALL omit the media title and post description from the shared caption text while retaining the trimmed source link if caption sharing is enabled in app settings, and SHALL omit the share intent subject.

#### Scenario: Sharing with title removal keeps only the source link
- **WHEN** caption sharing is enabled in app settings, the remove-title toggle is on, and the user shares a downloaded video with a title, description, and source link
- **THEN** the share intent text contains only the trimmed source link and the share intent subject is omitted

#### Scenario: Sharing with title removal and blank source link omits text
- **WHEN** the remove-title toggle is on and the downloaded media has a blank source link
- **THEN** both the share intent text and share intent subject are omitted

#### Scenario: Global caption setting off still omits text and subject
- **WHEN** caption sharing is disabled in app settings and the remove-title toggle is on
- **THEN** both the share intent text and share intent subject are omitted

### Requirement: Remove emojis from title and description
When the remove-emojis toggle is enabled and the remove-title toggle is off during "Download and share", the system SHALL strip Unicode emojis from the media title and post description while keeping the source link unchanged, normalize redundant horizontal whitespace and blank lines created by removal, and apply the same emoji stripping to the share intent subject.

#### Scenario: Standard and compound emojis are removed from title and description
- **WHEN** caption sharing is enabled, the remove-emojis toggle is on, and the media contains standard emojis, skin-tone modifiers, ZWJ sequences, flags, and keycap sequences in the title and description
- **THEN** all emoji sequences are removed from the title and description, extra spaces are collapsed, and the source link remains unchanged

#### Scenario: Non-emoji characters are preserved
- **WHEN** the remove-emojis toggle is on and the title contains Cyrillic text, Latin text, digits, punctuation, and URLs
- **THEN** those non-emoji characters remain intact in the shared caption and subject

#### Scenario: Emoji-only title is omitted from caption and subject
- **WHEN** the remove-emojis toggle is on and the media title contains only emojis and whitespace
- **THEN** the title part is omitted from the shared caption text, the share intent subject is omitted, and remaining non-blank parts (description and source link) are still included

#### Scenario: Identical title and description after emoji removal are deduplicated
- **WHEN** the remove-emojis toggle is on and stripping emojis makes the trimmed title equal to the trimmed description
- **THEN** the shared caption includes that text only once alongside the source link

### Requirement: Default caption formatting when both toggles are off
When both caption toggles are off during "Download and share", the system SHALL preserve the existing caption behavior: joining distinct non-blank trimmed title, description, and source link with blank lines when caption sharing is enabled in app settings, and setting the share intent subject to the trimmed title when non-empty.

#### Scenario: Default share joins title, description, and source link
- **WHEN** caption sharing is enabled in app settings and both caption toggles are off
- **THEN** the share intent text contains the distinct non-blank trimmed title, description, and source link separated by blank lines, and the share intent subject contains the trimmed title
