# Photo Guesser

A GeoGuessr-style party game for Android, played with **your own photos**: everyone's phone sends a few photos of places from Samsung Gallery to a tablet, then everyone guesses where each one was taken.

Built with Kotlin + Jetpack Compose, styled after Samsung One UI 9, with separate phone and tablet layouts.

## Features

- **Party mode** — a tablet (or any device) hosts; phones join by **scanning a QR code** or picking the host from a list. Connection runs over Google Nearby Connections (Bluetooth / Wi-Fi), no internet or server needed.
- **Photos proposed automatically** — each phone suggests random photos *of places* (on-device ML Kit filter skips screenshots, indoor shots, food and selfies), spread across different trips. Swap any photo before sending, with undo. Optional **photo pool**: pick only from one album.
- **Two ways to play**
  - *Speed bonus on*: everyone plays at their own pace, each in their own random order; the tablet shows live progress and a carousel of finished photos.
  - *Speed bonus off*: everyone guesses the same photo together, then a shared reveal.
- **Scoring** — up to 5,000 points for distance (scaled to how spread out the photos are) + up to 1,000 for speed.
- **Host options** — time per photo, photos per player, end the game/round early when X% are done, owner can guess their own photo, editable roasts & motivational quotes.
- **Profiles** — nickname + selfie (shown as map pins), permanent per-device ID so the **leaderboard** keeps your points when you rename.
- **Il Sindaco** — the winner gets crowned. *Jakinop!*
- **Satellite map** (Esri World Imagery + labels) or street map (OpenStreetMap), solo mode, privacy: the host deletes all received photos when the party ends.

## Install

Download `PhotoGuesser-<version>.apk` from [Releases](../../releases) and open it on your phone (allow installing from unknown sources). Android 12 or newer, Google Play services required.

The release APK is signed with a development key: when a newer version is signed with a different key you may need to uninstall first.

## Build

```
./gradlew :app:assembleDebug
```

Requires JDK 17+ and the Android SDK (compileSdk 37).

## Credits

- Icons: [oneui-icons](https://github.com/thatjoshguy67/oneui-icons) (MIT) and Material Symbols Rounded (Apache 2.0).
- Map tiles: © Esri, Maxar, Earthstar Geographics; © OpenStreetMap contributors.
- Libraries: Jetpack Compose, osmdroid, Haze, Coil, ML Kit, Google Play services (Nearby, code scanner), ZXing.

Ideas for iPhone players are in [proof of concept.md](proof%20of%20concept.md).
