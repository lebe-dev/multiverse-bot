# Architecture

- [Android appearance](#android-appearance)
- [Bot architecture](../architecture.md)

## Android appearance

The app and share activity follow Android's light and dark appearance. The Settings screen offers System, Light, and Dark; the choice is stored with the app settings and applied to the whole process. The app shell supplies the main screen headers and download progress artwork through Compose content slots. Light mode uses bundled ship interiors and a solid navigation dock. Dark mode draws a starfield and marks the selected destination with a ringed planet.

In dark mode, the Download screen draws up to three ships behind the controls using ten bundled sprites. Flights follow the job state and animate only during launch, progress changes, and successful departure. The app caps animation updates at 30 fps and suspends them off-screen, in Battery Saver, and when system animations are disabled.
