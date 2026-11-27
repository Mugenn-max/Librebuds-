# Release preparation

Use JDK 17, Gradle 8.9 and Android SDK Platform 35. The local test APK is
produced by:

```sh
gradle --no-daemon testDebugUnitTest lintDebug assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions
can package the same variant as the **LibreBuds-debug** artifact once the
workflow is run on GitHub. This variant is for hardware testing. Android
requires the same signing key for an in-place upgrade. An APK signed by a
different developer or CI key cannot replace an existing installation.

Before public distribution, finish the on-device checks on V1.2.23, record
supported and unsupported features, and choose the release version and
signing process. Keep the production key outside the repository. Verify the
signed APK with `apksigner verify`, inspect the permissions with
`aapt dump permissions`, and publish a SHA-256 checksum next to the APK.
Confirm a fresh install and an upgrade from the previous release signed with
the same key.

Audit committed paths and staged changes for raw captures, Bluetooth
addresses, credentials and signing files. Confirm the distributed APK
declares only Bluetooth permissions. Publish a release only after approval.
