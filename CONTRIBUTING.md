# Contributing to LibreBuds

If you've got another pair of earbuds working with LibreBuds, feel free to open a pull request. A small patch that reads the battery is a good place to start. You don't need to figure out every setting first.

## Adding a model

Start with [DeviceProfile.kt](app/src/main/java/org/librebuds/DeviceProfile.kt) and the [protocol notes](docs/protocol.md). Two models can share a Bluetooth service and still expect different commands. Check the packet format before reusing a decoder.

Keep the Android Bluetooth code separate from the code that reads and writes packets. The app uses `DeviceBackend` and `DeviceLink` to talk to either a real device or the simulator.

For each control you add, check which settings the earbuds report on startup. Change one setting, then read it back if possible. An acknowledgement alone doesn't tell you whether the change stuck. Leave untested controls disabled. Firmware updates and factory resets are outside the scope of this project.

## What to include in a pull request

- The model, firmware, Android version and what you tested on the earbuds.
- The Bluetooth service and packet format, with an example request and decoded reply. Point out anything you inferred from another app or model.
- [Tests](docs/testing.md) for reading and writing packets, including incomplete, malformed and unknown input. For a byte stream, cover both a packet split across reads and several packets arriving together.

Use made-up values in tests. Keep raw Bluetooth captures and Android bug reports private. Check your diff for names, addresses, serial numbers, account details, credentials and signing keys before pushing.
