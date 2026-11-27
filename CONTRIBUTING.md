# Contributing a device profile

Start with the exact retail model, firmware, Android version, and which actions
you tested. Describe the endpoint, wire format, and how you distinguished
queries, per-setting writes, acknowledgements and unsolicited updates.
Describe anything inferred from an app or another model as unverified.

Keep raw Bluetooth captures, Android bugreports, Bluetooth addresses, serial
numbers, account data, credentials and signing keys off GitHub. Share only
anonymized packet summaries and synthetic test vectors. Check the staged diff
before committing even when a file name matches an ignore rule.

For each proposed feature, record the request and a decoded response, then test
startup with different settings already saved on the earbuds. Add encoding and
decoding vectors and include malformed, truncated and unknown input. For a
stream transport, test fragmentation and multiple frames in one read.

Keep frame decoding and model-specific capability mapping independent of
Android Bluetooth I/O. Expose a setting only after its model-specific behavior
is established. Use verified queries for initial readback. Verify writes using
reported state where available. Firmware changes and factory reset are outside
this project's scope.
