# LibreBuds

An offline Android companion for **Baseus Bass EP10 Pro** earbuds. Requires Android 10 or newer. Hardware testing so far covers firmware V1.2.23.

[Download the signed v0.1.0 beta](https://github.com/Mugenn-max/Librebuds-/releases/tag/v0.1.0-beta)

**Switching from a test APK?** Export your saved EQ adjustments first. Android requires you to uninstall the debug build before installing the signed beta. Uninstalling clears local profiles and preferences.

| Home | Equalizer | One earbud in the case |
| --- | --- | --- |
| <img src="docs/screenshots/home.png" width="250" alt="Battery and noise controls"> | <img src="docs/screenshots/vocal.png" width="250" alt="Eight-band Vocal curve"> | <img src="docs/screenshots/docked.png" width="250" alt="Single-earbud battery display"> |

Screenshots use simulated earbud readings.

## Connect

1. Pair the earbuds in Android settings and close the Baseus app.
2. Open LibreBuds. Allow Nearby devices on Android 12+ and enable Bluetooth when prompted.
3. LibreBuds tries to recognize a connected pair. If needed, choose your paired EP10 Pro under **Device**.

## Controls

- **Home** shows left, case and right batteries. Swipe for numbers only. Pick Off, Transparency, Adaptive or ANC and adjust the ANC profile.
- **Equalizer** offers seven hardware presets. Bass boost selects Deep Bass. Vocal and custom curves are local adjustments. LibreBuds does not process phone audio or send custom filters to the earbuds.
- **Playback** includes spatial audio, LDAC and low latency. Available combinations depend on the earbuds.
- **Gestures** supports a limited set of assignments. **Device** shows firmware, connection details and refresh controls.

Open **Equalizer → Profiles** to start with a preset or a flat curve. Import Wavelet GraphicEQ text or EasyEffects output EQ JSON. Import samples eight bands from the left channel and rounds to whole dB within ±6 dB. It omits preamp, filter shapes, Q and other effects. Edit within ±12 dB and export the adjustments to Wavelet. For relative adjustments, keep the matching hardware preset active.

## Beta limitations and privacy

“In case” is an estimate when one bud reports zero, the other has charge and the case reports a level. Reconnection, single-bud controls and docking updates still need hardware confirmation. If settings time out, wake both earbuds and refresh. Firmware updates, reset and locator ringing are unsupported.

LibreBuds has no internet permission, accounts or telemetry. For a [bug report](https://github.com/Mugenn-max/Librebuds-/issues), use **Device → Connection diagnostics → Copy report**. Review it before sharing and describe what happened and which earbuds were out of the case. The report excludes Bluetooth addresses and device nicknames.

## Development

Use JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 34.0.0. Set `ANDROID_HOME` to the SDK directory.

```sh
gradle testDebugUnitTest testSimulationUnitTest lintDebug lintSimulation assembleDebug
```

See [testing](docs/testing.md), [protocol evidence and references](docs/protocol.md), [contributing](CONTRIBUTING.md) and [release preparation](docs/release.md).

LibreBuds uses the [MIT License](LICENSE). Doto is distributed under the [SIL Open Font License](app/src/main/assets/licenses/Doto-OFL.txt).
