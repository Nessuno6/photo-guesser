# Playing Photo Guesser on iPhone

You don't need to install any app from the App Store—just join over the same Wi-Fi in Safari.

---

## Step 1: Join the party (every time)

1. Connect your iPhone to the **same Wi-Fi** as the host device.
2. Open the **iPhone Camera** and scan the **QR code** shown on the host screen.
3. Tap the Safari link (`http://192.168.x.x:8080/?code=XXXX`), enter your nickname (and optional selfie), and tap **Join party**.

---

## Step 2: One-time iPhone Shortcut install (1 tap)

Download and add the signed **`PhotoGuesser`** Apple Shortcut once on your iPhone:

- **[Install PhotoGuesser.shortcut (1 tap)](https://github.com/Nessuno6/photo-guesser/raw/main/docs/PhotoGuesser.shortcut)** — tap to download, open it in Apple **Shortcuts**, and tap **Add Shortcut**. *(You can also install it offline directly from the host's Safari page via **"First time? Install iPhone Shortcut (1 tap)"**.)*

<details>
<summary>Or build the Shortcut manually (1 minute)</summary>

1. Open the built-in Apple **Shortcuts** app → tap **+** → rename it **`PhotoGuesser`** (exact spelling).
2. Add action **Find Photos**:
   - Tap *Add Filter* → **Is Not a Screenshot**
   - Tap *Add Filter* → **Media Type** is **Image**
   - **Sort by:** `Random`
   - Turn on **Limit** → `35` Photos
3. Add action **Repeat with Each** (input: `Photos`). Inside the loop, add:
   1. **Get Details of Images** → `Location` (from `Repeat Item`)
   2. **If** `Location` **has any value**:
      - **Get Details of Location** → `Latitude` (from `Location`)
      - **Get Details of Location** → `Longitude` (from `Location`)
      - **Resize Image** (`Repeat Item`, Longest Edge `1600`)
      - **Convert Image** (`Resized Image` to **JPEG**, Quality ~80%)
      - **Get Contents of URL**:
        - **URL:** `Shortcut Input`
        - **Method:** `POST`
        - **Headers:**
          - `X-Lat` = `Latitude`
          - `X-Lng` = `Longitude`
        - **Request Body:** `File` → `Converted Image`
   3. *(End If)*
4. *(End Repeat)*
5. *(Optional)* Add **Replace Text** (`Replace "/api/candidate" with "/?propose=1&"` in `Shortcut Input`), then **Open URLs** (`Updated Text`) so it jumps straight back to Safari automatically.

</details>

---

## Step 3: Pick & play!

1. In Safari, tap **Pick random photos (iPhone Shortcut)** → allow the Shortcut to run.
2. The host automatically filters out indoor/unrecognisable shots **in memory** (never saved to disk) and picks a varied set across your trips.
3. Back in Safari, preview your proposed photos, **Swap** any you don't want to share, and tap **Send photos**.

> **Don't want to set up the Shortcut?** Tap **Or pick photos manually** in Safari instead. If Safari strips GPS from a photo, you'll be prompted to tap the map to pin where it was taken.
