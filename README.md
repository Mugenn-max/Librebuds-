# LibreBuds

LibreBuds is a native Android 10+ companion app for wireless earbuds.
This debug build reads left, right and case battery and the current noise
mode from the Baseus Bass EP10 Pro over Classic Bluetooth. The protocol
was confirmed on firmware V1.2.23. The owner verified installation,
connection, all three batteries at 100%, and all three noise modes.
Lower battery percentages still need hardware verification.

The noise-control build adds Normal, Transparency, and ANC selection through
Adaptive, Indoor, Outdoor, Commuting, or Custom levels 1–5. It reads the
setting back after the earbuds acknowledge a change and reports a rejection
or a mismatch. The owner verified every noise control on V1.2.23 with LDAC disabled.

All seven EQ presets and persistence after refresh were hardware-verified
on EP10 Pro V1.2.23. The owner also verified all three spatial modes with LDAC off,
Cinema persistence, LDAC detection, and the app’s spatial guard. LDAC switching
and first-connect readback also passed the owner’s hardware test.

The gesture test build reads both earbuds and verifies edits for a limited
set of captured assignments. See the [targeted capture guide](docs/targeted-captures.md)
for evidence needed by the remaining features.

Pair your earbuds in Android Settings, close the Baseus app, then open
LibreBuds and select the paired EP10 Pro under **Device**. The app closes the connection
after each read or change. Select **Refresh settings** to read again. The
app remembers your selection locally and refreshes on launch and when
returning from the background. Automatic refresh reads both earbuds’ gesture
assignments and does not change settings. It follows Android's light or dark theme and has no
internet permission, accounts, telemetry or background service.

## Navigation

- **Home** shows the selected earbuds, last reported batteries, noise modes and ANC profiles.
- **Sound** groups EQ, spatial audio, Low Latency Mode and LDAC. Custom EQ drafts stay on your phone.
- **Gestures** shows each earbud separately, with menus for editable actions.
- **Device** manages selection and refresh, reads earbud firmware, and includes the offline dual-device guide.

Unavailable readings appear when the app has no reported value. Unsupported
controls remain visible as labels where they help explain a section.

## Build

Use JDK 17, Gradle 8.9, and Android SDK Platform 35. Set `ANDROID_HOME` to
your Android SDK directory and run:

```sh
gradle testDebugUnitTest lintDebug assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. On GitHub,
open a successful **Android APK** Actions run and download **LibreBuds-debug**
under **Artifacts**.

The device profile identifies the supported paired names and connection endpoint.
The RFCOMM adapter owns the socket. The activity manages permission, timeout
and connection status. The EP10 Pro decoder reads complete frames from the socket stream and
publishes only the settings returned by the earbuds.

See [protocol evidence](docs/protocol.md) and the
[device contribution guide](CONTRIBUTING.md).

LibreBuds is available under the [MIT License](LICENSE).

See [release preparation](docs/release.md) for signing, distribution and verification.

For an isolated emulator run and protocol simulation, see [local testing](docs/testing.md).
