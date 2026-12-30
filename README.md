# OpenIsle for Android

[OpenIsle](engine/README.md), an open engine for *Black & White* (2001), as an app for 64-bit ARM phones and tablets
with Android 9 or later and OpenGL ES 3. It contains none of the game: you bring your own copy. Creature Isle and the
Ultimate mod are used if they are in it.

## Get the APK

Download the newest one from the Releases page. Each build installs over the last and keeps your saved games.

## Bring in the game

1. Copy your `Black & White` folder (the one with `Data` in it) from the PC to the phone, as it is or as a zip. A zip is much faster.
2. In the app, choose the folder or the zip. It is copied into the app once. Windows programs, DLLs and old profiles are left out.
3. Delete your copy from the phone if you need the space.

## Touch

| | |
|---|---|
| Drag | Pull the land along |
| Tap | Use, pick up, put down, open a scroll or a door |
| Tap twice | Go there |
| Hold, then drag | Use the hand: stroke, slap, pour; flick to throw |
| Pinch | Nearer or further |
| Two fingers, drag or twist | Look round and turn |
| **Move / Act / Draw** | What one finger does: move the land, use the hand, or draw a miracle's shape |
| Back | The game's menu, or a step back |

Controllers, keyboards and mice work too. The start screen lists the controller's buttons.

## How it is made

- `engine/` is OpenIsle's source, untouched. For a newer version, replace `src` in it.
- `port/port.py` makes Android source from it during the build. If an expected line has changed, it stops and says which.
- `port/overlay/` has what is written anew: the window and the sound.
- `app/src/main/java/oiandroid/awt` stands in for the few parts of desktop Java's drawing that the engine uses.
- `tools/island.py` makes an island of our own, for the check on an emulator.

Build with `gradle assembleRelease` (JDK 21, Python 3, Android SDK 36).

## Licence

GPL-3.0, like OpenIsle; see also `engine/THIRD-PARTY.txt`. Not made or endorsed by the owners of Black & White.
