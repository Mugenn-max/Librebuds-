# LibreBuds

LibreBuds lets you check battery levels, switch noise modes and change EQ presets over Bluetooth.

It runs offline on Android 10 or later. You don't need an account. The app never asks for location or internet access.

[Download the beta APK](https://github.com/Mugenn-max/Librebuds-/releases/download/v0.1.0-beta/LibreBuds-0.1.0-beta.apk) · [Release notes](https://github.com/Mugenn-max/Librebuds-/releases/tag/v0.1.0-beta)

| Home | Equalizer | One earbud in the case |
| --- | --- | --- |
| <a href="docs/screenshots/home.png"><img src="docs/screenshots/home.png" width="250" alt="Battery and noise controls"></a> | <a href="docs/screenshots/vocal.png"><img src="docs/screenshots/vocal.png" width="250" alt="Eight-band Vocal curve"></a> | <a href="docs/screenshots/docked.png"><img src="docs/screenshots/docked.png" width="250" alt="Single-earbud battery display"></a> |

The screenshots use simulated readings.

## Supported earbuds

I built LibreBuds for my own Baseus Bass EP10 Pro, running firmware V1.2.23.

The BP1 Pro appears to share some of the same Bluetooth commands, but I haven't tested it. This build only recognizes EP10 Pro device names.

It does what I wanted for my own pair, so I probably won't be adding much myself. If you'd like to improve it or add support for your own earbuds, [pull requests are welcome](CONTRIBUTING.md).

## Getting started

1. Pair your earbuds in Android settings.
2. Close the manufacturer's app.
3. Open LibreBuds. Turn on Bluetooth if asked. On Android 12 or later, allow **Nearby devices**.
4. If your earbuds don't show up on their own, pick them under **Device**.

**Upgrading from a debug build?** Export your EQ profiles first. Android won't install the signed beta over a debug build, and uninstalling erases your saved profiles.

## What you can do

- **Home** shows the battery level for each earbud and the case. Swipe the earbuds to see just the percentages. Tap Off, Transparency, Adaptive or ANC to change noise modes.
- **Playback** lets you adjust spatial audio, LDAC and Low Latency Mode.
- **Gestures** lets you change some tap controls.
- **Equalizer** has seven factory presets and an editor for your own curves.
- **Device** shows the firmware version and connection diagnostics. You can also rename your earbuds within LibreBuds.

LibreBuds can't update firmware, reset your earbuds or ring a lost earbud.

## How the equalizer works

LibreBuds doesn't process audio itself.

| EQ option | Where it's stored | Does it change the sound? |
| --- | --- | --- |
| Factory presets (Baseus Classic, Deep Bass, Hi-Fi Live, Jazz, Classical, Treble Boost, Acoustic) | Earbuds | Yes |
| Vocal and custom curves | Phone | Only when applied in an audio app |

To hear a custom curve, export it and load it in Wavelet. If you started from a factory preset, leave that preset selected on the earbuds.

You can import Wavelet GraphicEQ text or EasyEffects output EQ JSON. LibreBuds [converts the curve to eight bands](docs/protocol.md#eq-and-spatial-audio). For stereo EQ it uses the left channel. Filter shapes, Q, preamp and other effects don't carry over.

Editing and exporting go up to ±12 dB. Imported curves and saved profiles are limited to ±6 dB.

## Known issues

- After reconnecting or putting one earbud back in the case, the app can show outdated settings or a command can time out. Wake both earbuds, then tap **Device → Refresh settings**.
- LibreBuds uses the battery readings to guess when a bud is in the case. Sometimes it gets this wrong.

## Beta stabilization

The focus is the existing EP10 Pro support rather than adding more models. The current release is a beta; a stable release will depend on verification of the supported device and build.

- [ ] Confirm that the Android APK workflow passes tests, lint and builds from a clean checkout.
- [ ] Reproduce and investigate stale settings and command timeouts after reconnecting or docking either earbud.
- [ ] Add simulator regression tests for any reproducible software-side fixes.
- [ ] Check reconnection, battery updates, noise modes, gesture readback and EQ preset readback on real EP10 Pro hardware.
- [ ] Verify a signed update preserves saved profiles and publish its checksum and known limitations.

The simulator cannot establish physical-device compatibility on its own. See [testing](docs/testing.md) and [release checks](docs/release.md). The checklist is a suggested scope for a future stable release, not a release date or commitment to new features.

## Reporting a bug

[Open an issue](https://github.com/Mugenn-max/Librebuds-/issues) and say which earbuds were out of the case and what you tried. Please include the report from **Device → Connection diagnostics → Copy report**. It leaves out Bluetooth addresses and nicknames. Nothing is sent automatically.

## About the project

LibreBuds is an independent project with no affiliation to Baseus. I built it with help from ChatGPT. To figure out the Bluetooth commands, I looked at what the official app sent to my earbuds and compared it with [notes from other open-source projects](docs/protocol.md#reference-evidence-and-licensing).

## Development

Use JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 34.0.0. Set `ANDROID_HOME` to the SDK directory.

```sh
gradle testDebugUnitTest testSimulationUnitTest lintDebug lintSimulation assembleDebug
```

[Testing](docs/testing.md) · [Bluetooth protocol](docs/protocol.md) · [Contributing](CONTRIBUTING.md) · [Signing a release](docs/release.md)

## License

[MIT](LICENSE). The Doto font is under the [SIL Open Font License](app/src/main/assets/licenses/Doto-OFL.txt).
