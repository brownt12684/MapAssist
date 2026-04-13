# MapAssist

MapAssist is an Android prototype for discrete turn-by-turn guidance on smart glasses.

## Current Architecture

The project is split into three modules:

- `phone-app`: Android phone companion that now has two input paths:
  - the active MVP path inspects the stock Google Maps navigation notification and forwards compact cues
  - the optional validation path uses the Google Navigation SDK turn-by-turn feed inside the app itself
- `glasses-app`: Android app intended for RayNeo glasses that renders the current maneuver and distance in a low-noise card UI.
- `shared`: common navigation model and parsing helpers used by both apps.

## Transport Decision

The `x23reamer` project in `C:\projects` answered the custom transport question well enough to pick a phone-heavy MVP path:

- Mercury-controlled BLE exists, but custom third-party BLE URIs are filtered by the launcher layer.
- The practical custom-app path is phone-hosted Wi-Fi/TCP with bootstrap data delivered out of band.
- `x23reamer` also shows that a glasses app can read bootstrap config from `/sdcard/Android/media/<package>/bootstrap.json`.

For MapAssist, that means:

1. phone app listens for Google Maps navigation notifications and normalizes them into a compact turn cue
2. phone app hosts a lightweight TCP server on the local network
3. glasses app reads `bootstrap.json` to learn the phone IP/port
4. glasses app connects back to the phone and renders incoming nav instructions

## Navigation SDK Notes

- `phone-app` now includes `com.google.android.libraries.navigation:navigation:6.0.1`.
- The SDK path is retained as a validation harness to compare official turn-by-turn output against notification-derived cues.
- Add `MAPASSIST_NAV_API_KEY=<your key>` to `%USERPROFILE%\.gradle\gradle.properties` or the repo `gradle.properties` before trying the SDK path.
- The phone app currently restricts packaged resources to `en` as a workaround for a string-format bug inside the Navigation SDK AAR during resource merging.

## Status

This commit gives you:

- a buildable RayNeo glasses IPC probe
- a phone-hosted TCP nav server
- a stock Google Maps notification parser and inspector that actively drives the glasses transport
- a Google Navigation SDK phone flow with:
  - SDK initialization
  - typed lat/lng destination entry
  - turn-by-turn feed registration
  - optional debug simulation
  - side-by-side validation against notification-derived cues when an API key is available

## Next Build Steps

1. Open the project in Android Studio.
2. Install the phone app on your phone and grant notification access.
3. Install the glasses app on the glasses with ADB.
4. Write a `bootstrap.json` file to the glasses with the phone IP and port.
5. Launch the glasses app from the RayNeo launcher and connect it to the phone.
6. Start navigation in Google Maps on the phone and verify live cues appear on the glasses.

Optional validation flow:

1. Add `MAPASSIST_NAV_API_KEY` to Gradle properties.
2. Grant location permission in the phone app.
3. Initialize the Navigation SDK, enter a destination latitude/longitude, and start a route.

Example bootstrap payload:

```json
{
  "host": "192.168.1.22",
  "port": 9384
}
```

Expected glasses location:

- `/sdcard/Android/media/com.mapassist.glasses/bootstrap.json`
