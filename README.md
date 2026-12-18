# LibreBuds

LibreBuds is an Android app for checking earbud batteries, switching noise modes and changing EQ presets. It runs on Android 10 and up. You don't need an account, and the app doesn't ask for internet access.

[Download the beta APK](https://github.com/Mugenn-max/Librebuds-/releases/download/v0.1.0-beta/LibreBuds-0.1.0-beta.apk) · [Release notes](https://github.com/Mugenn-max/Librebuds-/releases/tag/v0.1.0-beta)

## Will it work with my earbuds?

I built LibreBuds for my **Baseus Bass EP10 Pro** (firmware V1.2.23). That's the one model the app supports so far.

I probably won't add more models myself. If you'd like to add support for your own earbuds, [pull requests are welcome](CONTRIBUTING.md).

| Home | Equalizer | One earbud in the case |
| --- | --- | --- |
| <img src="docs/screenshots/home.png" width="250" alt="Battery and noise controls"> | <img src="docs/screenshots/vocal.png" width="250" alt="Eight-band Vocal curve"> | <img src="docs/screenshots/docked.png" width="250" alt="Single-earbud battery display"> |

The screenshots use simulated readings.

## Getting started

If you're switching from a debug build, export your EQ profiles before uninstalling it. Android won't install the signed beta over the debug build, and uninstalling clears your saved settings.

Pair your earbuds in Android settings and close the manufacturer's app. Open LibreBuds, turn on Bluetooth if prompted and allow Nearby devices on Android 12 or later. If LibreBuds doesn't pick up your earbuds automatically, select them under **Device**.

Swipe the earbuds on the home screen to see just the battery percentages. Tap Off, Transparency, Adaptive or ANC to change noise modes.

Open **Playback** for spatial audio, LDAC and low latency, or **Gestures** to change tap controls. Only some gestures are editable.

You can check the firmware version under **Device**. Firmware updates, factory resets and ringing a lost earbud aren't supported.

## How the equalizer works

The seven factory presets change the sound on the earbuds. Bass boost selects the Deep Bass preset.

Vocal and custom curves stay on your phone. LibreBuds doesn't process audio, so to hear those adjustments, export the curve and load it in Wavelet. If you started from a factory preset, leave that preset active on the earbuds.

You can [import curves](docs/protocol.md#eq-and-spatial-audio) from Wavelet (GraphicEQ text) or EasyEffects (output EQ JSON). Editing and exporting support ±12 dB. Imports and saved profiles are limited to ±6 dB.

## Known issues

Reconnecting or putting one earbud back in the case can leave the controls out of sync. If a command times out, wake both earbuds and tap **Device → Refresh settings**. "In case" is a guess based on the battery readings.

If you [report a bug](https://github.com/Mugenn-max/Librebuds-/issues), mention which earbuds were out of the case and what you tried. You can copy a short report from **Device → Connection diagnostics → Copy report**. It leaves out Bluetooth addresses and nicknames. Nothing gets sent automatically.

## Development

Use JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 34.0.0. Set `ANDROID_HOME` to the SDK directory.

```sh
gradle testDebugUnitTest testSimulationUnitTest lintDebug lintSimulation assembleDebug
```

[Testing](docs/testing.md) · [Bluetooth protocol](docs/protocol.md) · [Contributing](CONTRIBUTING.md) · [Signing a release](docs/release.md)

LibreBuds is licensed under [MIT](LICENSE). The Doto font uses the [SIL Open Font License](app/src/main/assets/licenses/Doto-OFL.txt).
