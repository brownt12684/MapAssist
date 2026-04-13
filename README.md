# MapAssist

MapAssist is an Android prototype for discrete turn-by-turn guidance on smart glasses.

## Version History

- `v0.1.0-wifi` is the earlier phone-to-glasses prototype that used Wi-Fi/TCP transport.
- `v0.2.0-bluetooth` is the current prototype that replaces Wi-Fi with a custom Bluetooth LE transport.
- Current development should treat the Bluetooth path as the active architecture.

## Current Architecture

The project is split into three modules:

- `phone-app`: Android phone companion that now has two input paths:
  - the active MVP path inspects the stock Google Maps navigation notification and forwards compact cues
  - the optional validation path uses the Google Navigation SDK turn-by-turn feed inside the app itself
- `glasses-app`: Android app intended for RayNeo glasses that renders the current maneuver and distance in a low-noise card UI.
- `shared`: common navigation model and parsing helpers used by both apps.

## Transport Decision

The `x23reamer` project in `C:\projects` answered the custom transport question well enough to prove that Mercury-controlled BLE exists, but it does not provide a usable third-party custom nav channel. For the current MVP, `MapAssist` uses its own app-to-app BLE transport instead:

- the phone companion parses the live Google Maps navigation notification
- the phone companion sends a compact `NavInstruction` payload over a custom BLE GATT service
- the glasses app listens on that BLE service and renders the received cue
- Wi-Fi is no longer required for the shipping path

For MapAssist, that means:

1. phone app listens for Google Maps navigation notifications and normalizes them into a compact turn cue
2. phone app publishes that cue over the custom BLE transport
3. glasses app receives the BLE payload and renders the incoming nav instruction

## Visual Asset Note

- Current maneuver icon work may temporarily reference Google Maps icon taxonomy during investigation.
- Before shipment, all production maneuver icons should be original `MapAssist` assets and not copied directly from the Google Maps APK.
- Treat any Google-derived styling as reference only.

## Navigation SDK Notes

- `phone-app` now includes `com.google.android.libraries.navigation:navigation:6.0.1`.
- The SDK path is retained as a validation harness to compare official turn-by-turn output against notification-derived cues.
- Add `MAPASSIST_NAV_API_KEY=<your key>` to `%USERPROFILE%\.gradle\gradle.properties` or the repo `gradle.properties` before trying the SDK path.
- The phone app currently restricts packaged resources to `en` as a workaround for a string-format bug inside the Navigation SDK AAR during resource merging.

## Status

This commit gives you:

- a buildable RayNeo glasses IPC probe
- a custom BLE transport between the phone companion and the glasses app
- a stock Google Maps notification parser and inspector that actively drives the BLE transport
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
4. Pair the phone and glasses over Bluetooth.
5. Launch the glasses app from the RayNeo launcher.
6. Start navigation in Google Maps on the phone and verify live cues appear on the glasses.

Optional validation flow:

1. Add `MAPASSIST_NAV_API_KEY` to Gradle properties.
2. Grant location permission in the phone app.
3. Initialize the Navigation SDK, enter a destination latitude/longitude, and start a route.
