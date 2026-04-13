# RayNeo Glasses App Development Notes

## Sources Used

These notes come from the local mirror and the authenticated Feishu pages I extracted during this session.

Key extracted files:

- [Quick Start](/C:/My%20Web%20Sites/playwright-output/Quick_Start_https_leiniao_ibg_feishu_cn_wiki_XcNpwYUU6iKXVHkx1y4cTkDtnTg.txt)
- [Capabilities & API](/C:/My%20Web%20Sites/playwright-output/Capabilities_API_https_leiniao_ibg_feishu_cn_wiki_Cy4pw0ewSinck4kyv2ncrtRhnhc.txt)
- [Mobile Connection & GPS Streaming](/C:/My%20Web%20Sites/playwright-output/9_Mobile_Connection_GPS_Streaming_https_leiniao_ibg_feishu_cn_wiki_Cy4pw0ewSinck4kyv2ncrtRhnhc.txt)
- [IPCSDK for Android](/C:/My%20Web%20Sites/playwright-output/IPCSDK_for_Android_https_leiniao_ibg_feishu_cn_wiki_QDBwwK022ixYcpkvun2c011Nnzc.txt)
- [IPC connection lifecycle](/C:/My%20Web%20Sites/playwright-output/3_3_Close_the_connection_https_leiniao_ibg_feishu_cn_wiki_QDBwwK022ixYcpkvun2c011Nnzc.txt)
- [Ring information](/C:/My%20Web%20Sites/playwright-output/4_1_Ring_information_https_leiniao_ibg_feishu_cn_wiki_QDBwwK022ixYcpkvun2c011Nnzc.txt)
- [Mobile GPS publishing streaming](/C:/My%20Web%20Sites/playwright-output/4_4_Mobile_GPS_publishing_streaming_https_leiniao_ibg_feishu_cn_wiki_QDBwwK022ixYcpkvun2c011Nnzc.txt)
- [ADB](/C:/My%20Web%20Sites/playwright-output/ADB_https_leiniao_ibg_feishu_cn_wiki_WzQ4w5SIuip8qMk3WddcHCvynZe.txt)

## Executive Summary

RayNeo app development for these glasses looks like an Android-on-glasses model with three separate concerns:

1. UI and rendering on the glasses
2. App-facing SDK access to system-managed data
3. Developer deployment/debugging

The docs do not present third-party apps as talking directly to phone Bluetooth stacks or ring hardware. Instead, the glasses OS appears to broker those connections and expose them to apps through RayNeo SDK helpers.

## App Entry Requirements

From `Quick Start`:

- Apps should enable `ViewBinding`.
- Apps should declare this metadata in the main module `AndroidManifest.xml`:

```xml
<meta-data
  android:name="com.rayneo.mercury.app"
  android:value="true" />
```

Without that metadata, the docs say the app icon will not appear in the glasses launcher.

## UI Model

From `Capabilities & API`:

- RayNeo uses a binocular UI model.
- The SDK provides `BindingPair` for left/right mirrored UI handling.
- Mentioned helpers:
  - `updateView`
  - `setLeft`
  - `checkIsLeft`
- Mentioned base abstraction:
  - `BaseMirrorActivity`

Meaning:

- the platform expects developers to think in left-eye/right-eye terms
- RayNeo provides helpers so app code can update both views together or only the left side when needed

## Major Capability Areas Advertised

The docs list these app-facing areas:

- binocular display
- focus management
- touch and gesture handling
- following-hand / smooth scrolling
- 3D effect support
- audio capture modes
- camera development
- IMU data acquisition
- mobile connection status
- GPS streaming from a connected phone

Only some sections were exposed in detail in the extracted text, but these are clearly part of the app-development surface.

## IPCSDK for Android

This is the main app-facing system data SDK.

The docs describe it as an SDK for third-party developers to access open data from the glasses.

Features explicitly exposed in the extracted pages:

- ring information acquisition
- ring long-press blocking
- ring touch/button separation
- mobile GPS data streaming

Device support explicitly shown:

- ring-related features: `X2`
- mobile GPS data streaming: `X2`, `X3`

## Internal App-to-System Connection Model

The IPC SDK uses a `Launcher` object:

```java
Launcher mLauncher = Launcher.getInstance(context);
mLauncher.enableLog();
mLauncher.disableLog();
mLauncher.addOnResponseListener(response);
mLauncher.removeOnResponseListener(response);
mLauncher.disConnect();
```

This strongly suggests:

- your app connects to a local service or broker in the glasses OS
- system data is pushed back through `OnResponseListener`
- this is an internal SDK/IPC interface, not a raw network or Bluetooth programming surface

## Ring APIs

The extracted docs expose these ring helpers:

```java
RingIPCHelper.registerRingInfo(this);
RingIPCHelper.unRegisterRingInfo(this);
RingIPCHelper.setRingIMU(MainActivity.this, true);
RingIPCHelper.setRingIMU(MainActivity.this, false);
RingIPCHelper.setRingLongClick(this, false);
RingIPCHelper.setRingLongClick(this, true);
RingIPCHelper.setRingSeparateButton(this, true);
RingIPCHelper.setRingSeparateButton(this, false);
```

Documented behavior:

- register or unregister ring info
- enable or disable ring IMU data
- block or restore ring long-press behavior that normally triggers Dock
- separate touchpad and lower button handling

When ring touchpad/button separation is enabled:

- touchpad events continue as `MotionEvent`
- lower buttons are delivered as `KeyEvent`
- the docs mention keycode `336`

## Ring Payload Details

The docs show `OnResponseListener` parsing JSON like this:

- `datatype == "ring_info"`
- `ring_connected`
- `ring_imu_status`
- `datatype == "ring_quaternion"`

`ring_imu_status` values shown by the docs:

- `-1`: ring not connected
- `0`: ring connected but IMU not enabled
- `1`: ring IMU enabled

What this tells us:

- the ring is a separately connected peripheral
- apps do not manage that low-level connection directly
- the glasses OS exposes connection state and sensor state through IPC

## Mobile Connection and GPS Streaming

This is the strongest phone-link evidence in the extracted docs.

From `Capabilities & API`:

```kotlin
private fun collectBleStatus() {
    MobileState.isMobileConnected().onEach { isConnected ->
        FLogger.d("isMobileConnected:$isConnected")
        mBindingPair.updateView {
            tvBleStatus.text = if (isConnected) "connect" else "disconnect"
        }
    }.launchIn(lifecycleScope)
}
```

This matters because:

- the sample explicitly names the function `collectBleStatus()`
- mobile connection status is exposed through `MobileState.isMobileConnected()`
- the sample updates a connection/disconnection UI state from that signal

This is not a formal transport spec, but it is strong evidence that the phone-glasses runtime link is BLE-related at least for state monitoring.

## GPS Streaming APIs

From the IPC SDK:

```java
GPSIPCHelper.registerGPSInfo(this);
GPSIPCHelper.unRegisterGPSInfo(this);
```

The docs say this is useful when glasses GPS acquisition is unstable and the user wants GPS from the connected phone.

The returned GPS streaming status payload includes:

- `datatype == " gps_push "`
- `resultCode`
- `resultMessage`

Documented `resultCode` meanings:

- `0`: phone connected
- `1`: phone not connected; reconnect phone and register again
- `2`: publish streaming timed out; check phone connection status and retry

GPS data fields shown in the sample:

- `mProvider`
- `mTime`
- `mElapsedRealtimeNanos`
- `mLatitude`
- `mLongitude`
- `mAltitude`

The docs also note:

- `onResponse` runs on a background thread
- UI updates should be moved to the main thread

## What This Says About Transport

Directly supported by the docs:

- app-to-glasses-system communication uses SDK helpers and listeners
- ring data is surfaced to apps by the glasses OS
- phone GPS is pushed to the glasses and surfaced to apps through IPC
- phone connection state is monitored through a BLE-named sample path

Strongly implied:

- ring-to-glasses runtime data is probably Bluetooth-based
- phone-to-glasses low-bandwidth runtime data is probably BLE/Bluetooth-based

Not explicitly proven by the extracted pages:

- exact BLE profile or GATT schema
- exact over-the-air payload format
- whether phone GPS uses BLE only or some hybrid transport hidden behind the system SDK

## Developer Workflow

Developer deployment and debugging are clearly separate from runtime app data.

From `ADB`:

- the development path is ADB-based
- X3 Pro has an ADB switch in system settings
- X2 requires:

```bash
adb shell settings put global mercury_install_allowed 1
```

Meaning:

- developer install/debug transport is ADB/USB-centric
- do not confuse the ADB path with the runtime phone/ring data path

## Best Current Architecture Model

Most likely end-to-end architecture:

1. Phone and ring connect to the glasses through system-managed links.
2. The glasses OS owns those links and normalizes them.
3. Third-party apps consume the resulting data through SDK abstractions such as:
   - `Launcher`
   - `RingIPCHelper`
   - `GPSIPCHelper`
   - `MobileState`
4. Developer tooling uses ADB for install/debug.

## Confidence

High confidence:

- launcher metadata requirement
- binocular UI model with `BindingPair` and `BaseMirrorActivity`
- existence of the IPC SDK and helper names
- ring payload fields `ring_connected` and `ring_imu_status`
- GPS payload fields `mLatitude`, `mLongitude`, `mAltitude`
- developer/debug path is ADB-based

Moderate confidence:

- phone runtime connection is BLE-based in practice
- ring runtime connection is Bluetooth-based in practice

Why only moderate:

- the extracted docs imply Bluetooth through helper naming and use cases, but they do not publish the raw transport protocol

## Bottom Line

If you are building apps for the glasses, the right mental model is:

- Android app on the glasses
- RayNeo binocular UI abstractions
- RayNeo system-managed IPC for phone/ring/system data
- ADB for deployment and debugging

The docs do not suggest that third-party apps should directly implement the Bluetooth transport themselves. The glasses OS appears to own the external connections and expose a higher-level app SDK on top.
