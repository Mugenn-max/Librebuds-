# LibreBuds

LibreBuds is a native Android 10+ companion app for wireless earbuds.
This debug build reads left, right and case battery and the current noise
mode from the Baseus Bass EP10 Pro over Classic Bluetooth. The protocol
was confirmed on firmware V1.2.23. The owner verified installation,
connection, all three batteries at 100%, and all three noise modes.
Lower battery percentages still need hardware verification.

Pair your earbuds in Android Settings, close the Baseus app, then open
LibreBuds and select the paired EP10 Pro. The app closes the connection
after the read. It follows Android's light or dark theme and has no
internet permission, accounts, telemetry or background service.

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
