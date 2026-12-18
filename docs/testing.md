# Testing LibreBuds

The debug and release builds talk to real earbuds. The simulation build uses the same screens and packet parser with an in-memory device. It installs separately as `org.librebuds.simulation`, has its own data and needs no Bluetooth permissions or hardware.

## Without an emulator

Use the [Android build setup](../README.md#development) and run the unit tests and lint checks from the project directory.

```sh
gradle --no-daemon testDebugUnitTest testSimulationUnitTest lintDebug lintSimulation
```

The simulation tests use Robolectric to run the activity with Android resources. They cover cases like reopening an EQ profile, cancelling a preset change while spatial audio is on and reading gesture assignments after reconnecting.

## On an emulator

For touch input, layout and process restarts, install the Android 35 AOSP image and run the emulator script.

```sh
sdkmanager 'emulator' 'system-images;android-35;default;x86_64' 'platforms;android-35' 'build-tools;34.0.0'
tools/test-simulation.sh
```

The script starts a temporary Android virtual device on separate emulator and ADB ports. It installs the simulation APK and sends commands only to that emulator. On Linux it checks for access to `/dev/kvm` before building.

Look in `app/build/simulation-artifacts/` for logs and screenshots. If a UI test fails, the script also saves the screen, accessibility tree and recent logcat output at the point of failure.

| Set this variable | When to use it |
| --- | --- |
| `LIBREBUDS_VISUAL_REVIEW=1` | Take a short set of compact dark-mode screenshots. |
| `LIBREBUDS_PREBUILT_APK` | Reuse a signed simulation APK by giving its path. |
| `LIBREBUDS_GRADLE` | Supply the Gradle executable if it's outside your PATH. |
| `LIBREBUDS_AVD_ROOT` | Put the temporary device on a drive with more free space. Some images need over 7 GiB. |
| `LIBREBUDS_EMULATOR_TAG` | Select an installed image tag other than `default`. |
| `LIBREBUDS_ALLOW_SOFTWARE_EMULATION=1` | Try software emulation if KVM is unavailable. It's slow and experimental. |

## On GitHub

The [Android APK workflow](../.github/workflows/android.yml) runs tests, lint and builds on branch pushes and pull requests. Test reports and previews appear in the run's artifacts. Start [Isolated Android simulation](../.github/workflows/simulation.yml) manually to run the emulator script.

## What needs real earbuds?

The simulator uses packet layouts from Bluetooth captures. The battery levels, delays and failures are made up for the tests. For example, a test can check that LibreBuds blocks a spatial audio change while LDAC is on. Only a hardware test can tell us whether the earbuds themselves would reject it.

The simulator rejects unknown commands. It has no replies for custom EQ writes, Find Device or factory resets. Record hardware results in the [protocol notes](protocol.md).
