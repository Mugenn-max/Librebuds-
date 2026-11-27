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
`ANDROID_HOME` can point at an SDK on a separate filesystem. Set
`LIBREBUDS_AVD_ROOT` to a writable directory on a filesystem with space
for the emulator’s writable disk. Some images impose their own minimum.
For example, the Google APIs image required about 7.2 GiB free for
userdata even with a smaller requested partition. `LIBREBUDS_EMULATOR_TAG`
selects the installed image tag. `LIBREBUDS_PREBUILT_APK` skips rebuilding
on a UI-only rerun and must point to a signed simulation APK.

The runner creates a temporary AVD, reserves separate emulator and ADB ports,
restricts USB access, and only addresses the emulator it started. The normal
APK stays off the emulator. Test output goes to
`app/build/simulation-artifacts/` by default. It includes Gradle output,
emulator and test logs, and screenshots. A UI failure also retains the
current screenshot, accessibility hierarchy and recent isolated logcat.
Set `LIBREBUDS_VISUAL_REVIEW=1` for a shorter compact dark-mode capture of
Home, Sound, Gestures, Device and the custom EQ editor.
Correct failures and rerun the same command. Use hardware acceleration on
hosts that provide it. On Linux the runner checks for usable `/dev/kvm`
before building. An explicit `LIBREBUDS_ALLOW_SOFTWARE_EMULATION=1` opts
into slow, experimental software CPU mode when a developer needs it.

The manually triggered [GitHub Actions workflow](../.github/workflows/simulation.yml)
uses a Linux hosted runner, checks access to KVM, runs the same isolated
suite and retains artifacts. Running it on GitHub requires that the
workflow be available on the repository’s default branch. The workflow
definition is prepared locally.

For protocol and simulator scenarios without an emulator, including
Robolectric lifecycle and view tests:

```sh
gradle --no-daemon testDebugUnitTest testSimulationUnitTest lintDebug lintSimulation
```

Robolectric is restricted to simulation tests and runs the activity
against the in-memory backend with Android resources. It covers selection
and gesture persistence, EQ conflict cancellation, visibility of the
custom intensity control, and saving and reopening a local EQ profile. The emulator run remains the check for
real Android layout, touch input, process restarts, and screenshots.

## Verified host setup

The command sandbox hid `/dev/kvm`. A read-only host check outside the
sandbox confirmed KVM API version 12 and usable AMD acceleration.
The full system image fit on the host's larger temporary filesystem.
The emulator still needed more writable-disk headroom than `/tmp`
provided. Setting `LIBREBUDS_AVD_ROOT=/var/tmp` let it boot from
that same SDK image without downloading another copy.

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
