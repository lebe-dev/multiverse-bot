# Architecture

- [Android appearance](#android-appearance)
- [Android library and download history](#android-library-and-download-history)
- [Android media viewer](#android-media-viewer)
- [Android share sheet](#android-share-sheet)
- [Bot architecture](../architecture.md)

## Android appearance

The app and share activity follow Android's light and dark appearance. The Settings screen offers System, Light, and Dark; the choice is stored with the app settings and applied to the whole process. The app shell supplies the main screen headers and download progress artwork through Compose content slots. Light mode uses bundled ship interiors and a solid navigation dock. Dark mode draws a starfield and marks the selected destination with a ringed planet.

In dark mode, the Download screen draws up to three ships behind the controls using ten bundled sprites. Flights follow the job state and animate only during launch, progress changes, and successful departure. The app caps animation updates at 30 fps and suspends them off-screen, in Battery Saver, and when system animations are disabled.

## Android library and download history

The Library storage sheet offers a destructive "Delete all videos" action. A confirmation states that the operation cannot be undone; confirming removes every video from the library, including pinned ones, along with its files. The Download screen keeps the last ten completed jobs in a "Downloaded" section, and its "Clear" action asks for confirmation before removing those history entries. Downloaded files stay in the library.

## Android media viewer

The full-screen viewer uses Media3 with its stock controller disabled for video. Photos and videos share the same vertical drag: swiping up enters full-screen landscape, and swiping down from there returns to the normal portrait viewer, while the same swipe in the normal viewer closes it. The top bar and playback controls fade out after a short idle period and return on tap. The play-pause button sits in the center of the video whenever the controls are visible. Horizontal swipes move to the previous or next item of the current library view: the viewer opens on the tapped item and follows the active library filter. Seeking is done with the progress slider. The built-in delete action is not offered inside the viewer. Videos replace the pin action with a subtitle button in the top bar; it is disabled when the video has no text tracks and opens the track list.

The built-in player remembers where a video stopped and resumes from that position. The Settings screen controls the shortest video that keeps a position (one minute by default). Positions are stored per library item and saved while playing, on pause, and when the viewer closes; reaching the end forgets the position so the next play starts over.

yt-dlp downloads Russian and English subtitles, including automatic captions, as sidecar files next to the video. Subtitle tracks are optional: when they cannot be fetched, the video itself is still delivered. The viewer lists those files together with any text tracks embedded in the container. Subtitles are off until the user picks a track in the top bar menu, which also offers an "Off" entry. The viewer keeps the screen awake while it is open, and the Download screen does the same while a job is active.

## Android share sheet

The share activity accepts shared text links, detects a supported URL, and offers Download, Download and share, audio-only, quality selection, sound removal, and delete-after-sharing. Captions follow the "Include caption on share" setting and combine title, post text, and source link without duplicates.

The share sheet has two transient caption toggles that start off and reset when the shared text changes: "Remove title" keeps only the source link in the caption and clears the share subject, while "Remove emojis" strips emojis from the title, post text, and subject without changing the link. "Remove emojis" is disabled while "Remove title" is active and remembers its previous value when title removal is turned off. Neither toggle is stored in app settings.
