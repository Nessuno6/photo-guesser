# Proof of concept: Cross-platform & Desktop Host ideas

Updated 2026-11-29.

- **Built:** Option A (embedded Ktor HTTP + WebSocket server + One UI web client + Apple Shortcut with host-side ML Kit & `Variety` filtering) and **Host & Play** (playing without a separate tablet).
- **Planned / Ideas below:** AirDrop ↔ Quick Share, Android Wi-Fi WebSocket client mode (#2), and a Windows Host with TV browser dashboard & optional NPU VLM filtering (#3).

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

1. ~~Build Option A (browser join)~~ — **Done** (Ktor CIO + WebSockets + One UI web client + Apple Shortcut + host-side ML filtering).
2. Add **Android Wi-Fi WebSocket client mode** (below) so Android phones can join any HTTP/WebSocket host without Nearby Connections.
3. Build the **Windows Host** (below) for TV/living-room parties and optional NPU-powered VLM photo filtering.
4. When a Quick Share SDK with AirDrop support is public, add Option B as a nicer way to send photos.

---

## Idea 2: Android Wi-Fi WebSocket client mode

### Why

Today Android phones connect to an Android host via Google Nearby Connections (`NearbyLink`), while iPhones connect over Wi-Fi WebSockets (`WebPartyServer`). Adding a lightweight **Wi-Fi WebSocket client** (~120 LOC with Ktor Client CIO) to `PlayerController` unlocks two things:

1. **Android phones can join a Windows/macOS/Linux host** (which has no Google Play Services Nearby Connections) while keeping the full native Android experience—Samsung Gallery scanning, on-device ML Kit filtering, `Variety` anti-clumping, and One UI 9 UI.
2. **Reliable Wi-Fi fallback** on Android devices where Bluetooth / Nearby Connections discovery is flaky.

### How it would work

- When the Android in-app QR scanner reads `http://<host-ip>:<port>/?code=XXXX`:
  - Try Nearby Connections first (or offer a *"Join over Wi-Fi"* option / automatic fallback if Nearby doesn't find the host within a few seconds).
  - Connect `WS /ws?token=<playerId>&name=<name>&id=<playerId>` using the exact same `ProtocolJson` + `Msg` protocol.
  - Upload the 10 locally-filtered, locally-approved photos via `POST /api/candidate?force=1` + `POST /api/confirm` (skipping host ML since the phone already filtered them) and fetch round photos from `GET /api/photo/{photoId}`.

---

## Idea 3: Windows Host (TV Dashboard + Optional NPU VLM)

### Why

Plugging a Windows laptop into a TV via HDMI turns Photo Guesser into a Jackbox-style living-room game—and a laptop with an NPU/GPU can optionally run a local **Vision-Language Model (VLM)** to judge *real human guessability*, not just outdoor vs. indoor.

### Architecture (minimal code duplication)

1. **Extract a `:shared` Kotlin JVM Gradle module** containing the platform-agnostic game logic:
   - `Geo.kt`, `Variety.kt`, `Models.kt`, `Flavor.kt`, `Leaderboard.kt`, and the core `HostController` + Ktor CIO `WebPartyServer`.
2. **Windows Host launcher (`:desktop-host`):**
   - Starts the Ktor server on local Wi-Fi and automatically opens a **fullscreen TV Host Dashboard** (`http://localhost:8080/host`, F11) in Edge/Chrome—reusing the One UI web stylesheet and Leaflet satellite map (QR code, player list, rules, live self-paced progress, completed-photo carousel, reveal map, and *Il Sindaco* podium).
   - Works on **Windows, macOS, and Linux** without maintaining a separate desktop UI codebase.
3. **Optional NPU / GPU VLM Photo Filter (upgrade over ML Kit):**
   - Behind a `PhotoJudge` interface, Android uses ML Kit (`PlaceClassifier`), while the Windows host can optionally call a local VLM (e.g., **Gemma 3 / Qwen2.5-VL / Phi-4-Vision** via ONNX Runtime DirectML/NPU or Ollama):
     - Scores each incoming iPhone/web photo `1–10` on *"Can a human actually guess where this was taken? (distinctive landmarks, architecture, coastline, street signs vs. generic sky/trees/close-ups)"*.
     - Can even generate custom round hints or tailored roasts for the worst guess.
