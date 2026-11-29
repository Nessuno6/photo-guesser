# Proof of concept: iPhone players in Photo Guesser

Status: idea / not built. Written 2026-11-28.

Today a party works only with Android phones: the tablet hosts, and phones join through Google's
Nearby Connections, which exists only on Android. This note describes two ways iPhone owners could
join the same party without a native iOS app.

---

## Option A: join through the browser (possible today)

### How it would work

1. **The tablet hosts a small web server** inside the app, next to Nearby Connections.
   The lobby shows a QR code with an address such as `http://192.168.1.20:8080`.
2. **The iPhone scans the QR code.** Safari opens a web page styled like the app. Nothing is installed.
3. **Sending photos:** the page uses the normal file picker (`<input type="file" accept="image/*" multiple>`),
   so the player chooses about 10 photos from Photos or Files. They are uploaded to the tablet and saved in
   the party folder like everyone else's.
4. **Playing:** a WebSocket carries the same game messages the Android phones already use
   (`Lobby`, `RoundStart`, `Guess`, `Reveal`, `GameOver`). The page shows the photo, an OpenStreetMap map
   (Leaflet) to tap a guess, the timer, results and the scoreboard.
5. **The tablet sees one lobby.** App players and browser players are mixed. An Android phone without
   the app could also join this way.

### Changes to the app

- Put the connection behind a common `Transport` interface, with two implementations:
  `NearbyTransport` (the current `NearbyLink`) and `WebTransport` (an embedded HTTP + WebSocket server,
  for example Ktor CIO). `HostController` talks to both at once.
- Bundle a single web page in the app assets: upload with pin-on-map, guess screen, scoreboard.
- On the tablet, check incoming photos with `PlaceClassifier` and warn about ones that look indoors,
  because the browser can't run the filter before upload.

### Limits

| Limit | Why | Workaround |
|---|---|---|
| Photo location usually missing | Safari's photo picker normally removes GPS data from the files it hands to web pages | Pin each photo on the map (same flow the app uses for gallery photos without a location). Photos picked from the Files app may keep their location; use it when present. |
| Same Wi-Fi needed | The browser reaches the tablet over the local network, not Bluetooth | Use the tablet's hotspot when away from home. Guest/public Wi-Fi often blocks devices from seeing each other. |
| Extra permission on the tablet | Apps targeting Android 17 need `ACCESS_LOCAL_NETWORK` to accept incoming connections | Ask for it once when hosting. |
| No HTTPS | A local server has no trusted certificate | Not needed: file upload, maps and WebSockets work over plain HTTP on the local network. |

---

## Option B: send photos with AirDrop ↔ Quick Share (future)

Google has started making **Quick Share work with AirDrop** (first on Pixel phones), so an iPhone can send
files to an Android device directly. That would let an iPhone player send photos to the tablet
from the iOS share sheet, possibly with their location kept (in the share sheet, *Options → Location* or
*All Photos Data*).

What's missing today: **there is no public Quick Share SDK** that a third-party app like Photo Guesser can
use to receive those transfers inside the app, and Galaxy tablets don't have the AirDrop bridge yet.

When an SDK is available for everyone, the flow could be:

1. The tablet's lobby shows "Send from iPhone with AirDrop".
2. The iPhone player shares ~10 photos to the tablet.
3. The app receives them, reads the EXIF location (pinning by hand when it's missing) and adds them to
   the party folder under that player's name.
4. Guessing still happens in the browser (Option A), since AirDrop only moves files.

So Option B would improve **sending photos** (better location data, no upload page), while Option A is
still needed for **playing**.

---

## Suggested order

1. Build Option A (browser join): it works today with any phone.
2. When a Quick Share SDK with AirDrop support is public, add Option B as a nicer way to send photos.
