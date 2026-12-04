# Architecture

- [Android appearance](#android-appearance)
- [Bot architecture](../architecture.md)

## Android appearance

The app and the Android share sheet use the Space palette. The app shell draws the starfield behind every main screen and supplies the illustrated headers and download progress artwork through Compose content slots. The navigation dock marks the selected destination with a ringed planet.

The Download screen draws up to three ships behind the controls using ten bundled sprites. Flights follow the existing job state and animate only during launch, progress changes, and successful departure. The app caps animation updates at 30 fps and suspends them off-screen, in Battery Saver, and when system animations are disabled.
