# Photo Guesser

A GeoGuessr-style party game for Android, played with **your own photos**: everyone's phone sends a few photos of places from Samsung Gallery to a tablet, then everyone guesses where each one was taken.

Built with Kotlin + Jetpack Compose, styled after Samsung One UI 9, with separate phone and tablet layouts.

## Features

- **Party mode & Host & Play** â€” a tablet (or any device) hosts, or one phone taps **Host & play** to host and play at the same time (no tablet needed). Android phones join via Nearby Connections (Bluetooth / Wi-Fi); **iPhones join via Safari + Apple Shortcut** on the same Wi-Fi with host-side ML filtering.
- **Photos proposed automatically** â€” each phone suggests random photos *of places* (on-device ML Kit filter skips screenshots, indoor shots, food and selfies), spread across different trips. Swap any photo before sending, with undo. Optional **photo pool**: pick only from one album.
- **Two ways to play**
  - *Speed bonus on*: everyone plays at their own pace, each in their own random order; the tablet shows live progress and a carousel of finished photos.
  - *Speed bonus off*: everyone guesses the same photo together, then a shared reveal.
- **Scoring** â€” up to 5,000 points for distance (scaled to how spread out the photos are) + up to 1,000 for speed.
- **Host options** â€” time per photo, photos per player, end the game/round early when X% are done, owner can guess their own photo, editable roasts & motivational quotes.
- **Profiles** â€” nickname + selfie (shown as map pins), permanent per-device ID so the **leaderboard** keeps your points when you rename.
- **Il Sindaco** â€” the winner gets crowned. *Jakinop!*
- **Satellite map** (Esri World Imagery + labels) or street map (OpenStreetMap), solo mode, **GitHub auto-update** setting, privacy: the host deletes all received photos when the party ends.

## iPhone players

iPhones don't need an appâ€”scan the QR code below with your iPhone Camera to open the **1-minute iPhone Shortcut & join guide** ([docs/iphone-setup.md](docs/iphone-setup.md)):

<p align="left">
  <a href="docs/iphone-setup.md">
    <img src="docs/iphone-setup-qr.png" alt="QR code for iPhone setup instructions" width="200" />
  </a>
</p>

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
- Map tiles: Â© Esri, Maxar, Earthstar Geographics; Â© OpenStreetMap contributors.
- Libraries: Jetpack Compose, osmdroid, Haze, Coil, ML Kit, Google Play services (Nearby, code scanner), ZXing.

Ideas for iPhone players are in [proof of concept.md](proof%20of%20concept.md).

## Contributors

- **IlDea** ([@Nessuno6](https://github.com/Nessuno6))
- **Antigravity** (AI coding assistant)