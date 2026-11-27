# Local testing

The normal Android debug and release variants use the physical Bluetooth
backend. The separate simulation variant has package
`org.librebuds.simulation`, a visible simulation label and its own app data.
It ships without Android Bluetooth permissions, the Bluetooth hardware
requirement, or the physical RFCOMM implementation. It uses the same
screens and protocol parser over in-memory streams.

## Run the suite

Install Android SDK Platform 35, Build Tools 34.0.0, Android Emulator and the
Android 35 x86_64 AOSP system image in your local SDK. With JDK 17 and Gradle 8.9:

```sh
sdkmanager 'emulator' 'system-images;android-35;default;x86_64' 'platforms;android-35' 'build-tools;34.0.0'
tools/test-simulation.sh
```

Set `LIBREBUDS_GRADLE` to a Gradle executable if it is outside your PATH.
The runner creates a temporary AVD, reserves separate emulator and ADB ports,
restricts USB access, and only addresses the emulator it started. The normal
APK stays off the emulator. Test output goes to
`app/build/simulation-artifacts/` by default. It includes Gradle output,
emulator and test logs, and screenshots. A UI failure also retains the
current screenshot, accessibility hierarchy and recent isolated logcat.
Correct failures and rerun the same command. Use hardware acceleration on
hosts that provide it. On Linux without KVM, the runner tries the emulator's
experimental software CPU mode. Boot can be much slower and support may
vary by emulator version.

For protocol and simulator scenarios without an emulator:

```sh
gradle --offline --no-daemon testDebugUnitTest testSimulationUnitTest lintDebug lintSimulation
```

## Evidence boundaries

The simulator uses observed packet layouts for battery, noise, firmware, EQ
presets, spatial audio, latency, LDAC and the supported gesture subset.
State values, timings, missing-case responses and failure cases are test
fixtures. In particular, the simulated interaction between LDAC, latency
and spatial audio exercises the documented UI behavior. A simulator pass
cannot satisfy the hardware column in the [protocol table](protocol.md).
Unsupported opcodes fail explicitly. The simulator contains no responses for
custom EQ filters, locator ringing or reset.

## Expansion boundaries

A device profile describes the connection endpoint and supported controls.
The screen consumes settings and capabilities. Its callbacks use
`DeviceBackend` and `DeviceLink` for discovery and sessions. The EP10 Pro
codec reads and writes streams without Android Bluetooth types. Additional
models can supply another codec over the same boundary. Android-specific
permission and socket code lives in the physical source set.

A future Linux frontend can adapt BlueZ discovery and session streams at
that boundary. PipeWire audio routing and software equalization belong in
a separate host audio layer because they do not write earbud firmware.
AutoEq import should likewise target that software audio layer. A profile
saved for the host and filters acknowledged by an earbud are distinct
states. This keeps future platform work outside the Android release path.
