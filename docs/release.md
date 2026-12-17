# Android beta releases

Use the [build environment](../README.md#development) and a clean checkout. Confirm the version name and increment the version code for each update.

```sh
gradle testDebugUnitTest testSimulationUnitTest lintDebug lintSimulation assembleDebug assembleSimulation assembleRelease
bash tools/sign-release.sh /path/to/private/keystore librebuds
```

Keep the signing key and its password outside the repository with secure backups. Android requires the same signing identity for updates. The script prompts for credentials, verifies the APK signature, checks Bluetooth permissions and writes a SHA-256 checksum under `app/build/outputs/apk/release/`.

The v0.1.0-beta certificate SHA-256 fingerprint is `0fa6023c9833c0e0eff434a84403d4d1f72730e5d32b104ef3d2a3d37a635e2e`.

Publish the signed APK with a versioned filename and regenerate its checksum after renaming. Attach both files to a GitHub prerelease tagged at the tested commit. Verify the uploaded checksum and tag. Keep debug, simulation and unsigned builds out of release assets.

## Before a stable release

- Verify Nearby devices approval, Bluetooth enablement and reconnection with an already paired EP10 Pro.
- Dock and remove each side in turn. Check battery labels, timeouts, mode changes and gesture availability.
- Check hardware preset readback and local EQ import/export on a phone.
- Confirm that installing a signed update preserves local profiles.

Record device and firmware details alongside [hardware evidence](protocol.md). Simulated results alone cannot verify Bluetooth behavior.
