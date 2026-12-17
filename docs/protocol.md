# EP10 Pro protocol evidence

Target hardware is the Baseus Bass EP10 Pro running V1.2.23.

## Capture findings

All three owner-provided Android H4 snoops were readable. BlueZ `btmon` decoded
the SDP, L2CAP and RFCOMM traffic, and a local parser compared direction and
payload lengths after stripping RFCOMM headers and FCS. Capture order below
follows the submitted list.

| Capture | RFCOMM DLCIs carrying control data | Relevant observations |
| --- | --- | --- |
| 1 | 2 | Startup, L/R/case battery, all three noise modes, custom ANC changes |
| 2 | 2, 3 | Battery and startup repeats, ANC levels and environment selectors, LDAC query and change, EQ traffic |
| 3 | 2, 3 | Reconnects and startup, battery and ANC readback, LDAC, gesture v2 and Find Device exchanges |

SDP advertises Serial Port UUID `00001101-0000-1000-8000-00805f9b34fb`
on RFCOMM server channel 1 over L2CAP PSM 3. DLCIs 2 and 3 both encode
server channel 1 with opposite direction bits. Android resolves the channel
by UUID. The HFP traffic on a different channel is unrelated.

Application traffic uses `BA opcode [payload]` from phone to earbuds and
`AA opcode [payload]` in the other direction. No application length or checksum
bytes appear in the observed readback frames. RFCOMM has its own FCS, which
Android handles below the socket API. The receiver consumes bytes by opcode
length because socket reads can split or combine application frames. It ends
the read with partial results if it encounters unknown framing instead of
guessing a boundary inside a payload.

The official app repeatedly sends `BA 02` early in a connection and receives
`AA 02`. Case data can follow in a later unsolicited report. When opening
the control screen, the app sends `BA 01` and receives a series of status
reports, including battery and case. It also sends `BA 33`, `BA 35` and
`BA 3B`; some reconnects show `BA 33` receiving its reply before `BA 01`.
LibreBuds uses a reduced sequence, `BA 02` then `BA 33` after a complete battery
frame, with `BA 01` after ANC if case data is still missing. The owner confirmed the read-only build works on V1.2.23. Fields that never arrive stay
unavailable after the foreground timeout.

The decoder checks each side tag and percentage independently. A missing or out-of-range percentage never supplies a value for the opposite side. Single-side tests use synthetic four-byte reports with 255 for an unknown percentage. Actual single-earbud framing and ANC support remain unverified. After a noise report, normal refresh allows 2.5 seconds per optional step within the existing 12-second session deadline. Automatic gesture queries target sides with readings. The UI infers “In case” from a zero reading when the opposite side reports charge and the case level is available. This heuristic needs hardware verification.

## Reference evidence and licensing

| Reference | Reviewed revision | License evidence |
| --- | --- | --- |
| [baseus-desktop](https://github.com/elaxptr/baseus-desktop/tree/588f880b655a80387ee92bf1334023a9eaedbdb8) | `588f880b655a80387ee92bf1334023a9eaedbdb8` | [Full MIT license and copyright notice](https://github.com/elaxptr/baseus-desktop/blob/588f880b655a80387ee92bf1334023a9eaedbdb8/LICENSE) |
| [B4S](https://github.com/hoan02/b4s/tree/8fd9ff989bcfdeeb54f0bef070475ab3dcbfe132) | `8fd9ff989bcfdeeb54f0bef070475ab3dcbfe132` | [README declares MIT](https://github.com/hoan02/b4s/blob/8fd9ff989bcfdeeb54f0bef070475ab3dcbfe132/README.md). No standalone license text or copyright notice was found in the tracked tree. |

LibreBuds uses its own Kotlin implementation. The upstream sources are reference
material. Preserve copyright and permission notices if importing MIT-licensed code.

- baseus-desktop separates codecs by model. Its BP1 Pro notes report BLE GATT and
  Classic SPP control and both bare and wrapped Classic traffic. Its BP1 Ultra
  profile uses length and CRC framing. The Bowie MC1 notes show another model that
  shares command families but differs in payloads. Its framing overview's SPP
  wording is older than these model-specific observations.
  [BP1 Pro](https://github.com/elaxptr/baseus-desktop/blob/588f880b655a80387ee92bf1334023a9eaedbdb8/docs/protocol/bp1-pro-anc.md)
  [BP1 Ultra](https://github.com/elaxptr/baseus-desktop/blob/588f880b655a80387ee92bf1334023a9eaedbdb8/docs/protocol/bp1-ultra.md)
  [Bowie MC1](https://github.com/elaxptr/baseus-desktop/blob/588f880b655a80387ee92bf1334023a9eaedbdb8/docs/protocol/bowie-mc1.md)
- B4S's catalog marks EP10 Pro experimental. Its desktop profile selects BP1
  family framing over BLE from a configuration dictionary, and its Android
  source review instead reports an exact EP10 Pro name guard for Classic with
  the unwrapped branch. The Android Classic code uses the standard SPP UUID.
  A bare GATT notification is a complete message. An RFCOMM socket read can
  split or combine messages. The EP10 Pro capture needs to resolve which
  transport and frame boundaries are actually used.
  [EP10 Pro profile](https://github.com/hoan02/b4s/blob/8fd9ff989bcfdeeb54f0bef070475ab3dcbfe132/src-tauri/catalog/models/bass-ep10-pro.json)
  [Android transport review](https://github.com/hoan02/b4s/blob/8fd9ff989bcfdeeb54f0bef070475ab3dcbfe132/docs/protocol/android-transport-source.md)

## Protocol verification table

Capture confirmation records what the official app and earbuds exchanged.
Hardware testing records what LibreBuds has demonstrated on a physical unit.
Battery and startup reads use the hardware-verified path. The app sends the
noise write only after the user chooses a setting and the device answers a
noise query on that socket.

| Feature | Reference-derived expectation | Capture-confirmed on EP10 Pro V1.2.23 | LibreBuds hardware-tested |
| --- | --- | --- | --- |
| Control endpoint and framing | B4S Android analysis predicts Classic SPP and the unwrapped branch. baseus-desktop documents bare BP1 Pro framing over RFCOMM. | SDP UUID 1101, server channel 1, bare BA/AA, no application checksum observed. All three captures. | Connection confirmed by the owner. |
| Bud batteries | B4S documents `BA 02` and a four-byte battery payload. | `BA 02` → `AA 02 64 00 64 01`. The middle and last bytes identify left and right. All three captures. | Left and right matched the Baseus app at 100%. The owner later confirmed LibreBuds and Baseus matched at 80% left and 90% right. |
| Case battery and startup | BP1 notes identify `AA 27`. B4S describes `BA 01` as a state reread and also lists a separate case query. | `AA 27 64 00` arrives without a dedicated case query and in startup exchanges. All three captures. The second payload byte was always zero here. | Case matched the Baseus app at 100%, including the later lower-earbud-battery test. Lower case levels are pending. |
| Current noise mode | B4S predicts `BA 33` / `AA 33` and documents a longer payload in parts of its implementation. | `BA 33` → four-byte `AA 33 mode parameter`: normal `00 FF`, ANC `01 xx`, transparency `02 FF`. All three captures. | Normal, ANC and Transparency individually confirmed. |
| ANC changes and profiles | B4S documents `BA 34 mode parameter` and parameters `65`–`68` plus custom levels 1–5. | Observed custom levels and four environment selectors. `AA 34 01` is success followed by separate `AA 33` readback. Captures include `AA 34 0B` rejection. The exact UI action chronology is unavailable. | Owner verified Normal, Transparency, all four ANC profiles and all five custom levels with LDAC disabled. |
| Firmware version | BP1-family references describe `BA 19`; BP1 Ultra notes decode major/minor nibbles plus a decimal patch byte. | `BA 19` returned `AA 19 01 12 17 12 17`, which decodes as 1.2.23 for both earbuds and matches the reported test firmware. | LibreBuds display check pending. |
| Low Latency Mode | B4S identifies the BP1 family `AA 23` game-mode state and `BA 24` write. | `BA 24 01/00` returned `AA 24 01`, followed separately by `AA 23 01/00`. A startup burst also reports `AA 23`. | LibreBuds switching and LDAC guard pending. |
| Custom EQ | B4S describes BP1 Pro custom index 101, eight bands and gain encoding. | EP10 Pro captures contain factory filter writes, but no labeled eight-band custom write or individual filter readback. | Eight-band editor saves local profiles only. Applying to earbuds is pending. |
| Rename and defaults | Reference models use differing device-setting paths. | EP10 Pro returned `AA 36 01`, but there is no captured rename or reset write and readback. | Local rename and forget only. Reset pending. |
| LDAC | B4S predicts `BA 74` query and `BA 75 00/01` change. | `AA 74 00/01` and `AA 75 01` observed, including both requested values in captures 2 and 3. Codec restrictions still need an isolated test. | Owner verified LDAC detection and switching with readback after reconnect on V1.2.23. |
| EQ presets | B4S identifies `BA 30` / `AA 30` for preset index and `BA 31` for the filter data. | Capture 2 has independent preset index and filter write exchanges. `BA 31` writes carried indices 00, 01, 03, 07–0A and six or seven filter tuples. `AA 31 01` acknowledged the writes, and a later `AA 30 0A` reported the last index. All seven preset payloads match the BP1 Pro reference byte for byte, supporting its labels. Custom filter readback remains unresolved. | Owner verified all seven presets and persistence after refresh on V1.2.23. |
| Gestures | B4S's experimental EP10 Pro catalog selects legacy. | `AA 8B 01` advertises v2, and captures 2 and 3 contain v2 exchanges. In capture 3, `BA 8C side FF` returns the side followed by four layout/function pairs. `BA 8D side layout function` returned the two-byte payload `01 01`; a later query exposed updated assignments. Base action labels follow the reference mapping. Child mappings remain unresolved. | LibreBuds readback and limited edits await hardware testing. |
| Find Device | B4S predicts `BA 10` with side and start/stop payload. | Capture 3 shows side selectors 00 and 01, each with start 01 and stop 00. All four requests returned `AA 10 01`. That reply acknowledges the request. Actual sound and stop behavior, especially after disconnect, await validation. | Pending |
| Spatial audio | B4S maps values 00/01/02 to Normal/Music/Cinema and treats `AA 43` as status. | `BA 42` / `AA 42` read state. `BA 43 00/01/02` writes, and `AA 43 01` acknowledges success. Capture 1 shows two Music requests rejected with `0B` during an LDAC-enabled session. | Owner verified all three modes with LDAC off and Cinema persistence. With LDAC on, LibreBuds blocked Music and Cinema without sending a write. |
| Dynamic Sound, Bass Boost and Dynamic Balance | Reference family has a bass state opcode, with incomplete EP10 Pro coverage. | Captures 2 and 3 show `BA 92` / `AA 92` and short and long `AA 91` reports. In capture 2, mode 01 returned an extra intensity byte at each of 01, 02 and 03; modes 00 and 02 returned a single state byte. Mapping those modes to the official app labels and identifying an explicit read query still require a targeted capture. | Pending |

The shared BP1 Pro and EP10 Pro command families support further comparison.
Transport, framing, payload and feature behavior still need per-model validation
before sharing a runtime profile.

## Noise-control writes

| Setting | Captured write | Matching state payload after `BA 33` |
| --- | --- | --- |
| Normal | `BA 34 00 FF` | `00 FF` |
| Transparency | `BA 34 02 FF` | `02 FF` |
| ANC Adaptive | `BA 34 01 68` | `01 68` |
| ANC Indoor | `BA 34 01 66` | `01 66` |
| ANC Outdoor | `BA 34 01 67` | `01 67` |
| ANC Commuting | `BA 34 01 65` | `01 65` |
| ANC Custom 1–5 | `BA 34 01 01` through `BA 34 01 05` | `01 01` through `01 05` |

The label mapping follows B4S's `NoiseReduceDataModel.f` mapping. The values
were seen on the EP10 Pro in the captures. Adaptive had one observed success
and three `AA 34 0B` rejections. The captures alone do not establish the
cause of that rejection. LibreBuds queries `BA 33` after either a success
or a rejection and shows the reported state. A missing reply or transport
failure leaves the write outcome unverified. Writes are never retried
automatically. The owner tested all eleven controls successfully on V1.2.23
with LDAC disabled. Behavior with LDAC enabled still needs verification.

## EQ and spatial audio

LibreBuds reads spatial mode before applying a factory EQ preset. If spatial
is active, it asks the user whether to disable it. An approved change first
sets spatial mode to Normal and checks its readback before writing EQ. The
app then reads back the EQ index and spatial mode. After changing spatial
audio directly, the device's EQ index is queried to detect any change.
Whether this firmware internally changes the applied filter curve without
changing its reported EQ index remains unverified.

The custom editor supports named local drafts, editing, renaming, deleting
and resetting eight bands. Its ±6 dB range and 1 dB step are local editing
choices, informed by the official graph and subject to hardware validation.
There is no device write path or active earbud profile indication for drafts.

## Equalizer presets

Capture 2 contains all seven preset frames used by this build. The index and
every filter byte matched the pinned B4S BP1 Pro catalog. LibreBuds sends
`BA 30` to read the current preset. A user selection sends `BA 31`, the
captured index, and six or seven eight-byte filter records. After `AA 31`,
the app queries `BA 30` again to verify the reported index, including after
a rejection. This verifies the selected preset index. Individual filter
values have no confirmed readback path. Custom EQ remains pending.

| Index | Preset label |
| --- | --- |
| 00 | Baseus Classic |
| 01 | Deep Bass |
| 03 | Hi-Fi Live |
| 07 | Jazz |
| 08 | Classical |
| 09 | Treble Boost |
| 0A | Acoustic |

## Spatial audio and LDAC

The APK reads spatial mode with `BA 42` and LDAC configuration with `BA 74`.
Before a user-requested spatial write, it queries LDAC on the same connection.
It blocks Music and Cinema while the earbuds report LDAC enabled. Music
rejection was observed in capture 1. Applying the same app restriction to Cinema is based on the reference codec
guard. The hardware test confirmed the app guard for both modes. Firmware
rejection of Cinema with LDAC enabled remains unverified. The owner also
reported needing one refresh after the initial connection for correct readings.
The app does not change LDAC when selecting a spatial mode. After any spatial
write acknowledgement it reads back with `BA 42`, including after a rejection.
The displayed LDAC value describes the earbud setting reported by `AA 74`,
not the codec negotiated by Android audio. LDAC changes in the capture were verified after reconnect. LibreBuds now
sends `BA 75 00/01` only after an explicit user selection, consumes the
`AA 75` acknowledgement, closes the old session, then checks `BA 74` on a new
connection. A rejection, mismatch, or link failure is shown to the user.
The write is never automatically retried.

The captured `BA 01` startup bursts ended with `AA 80`. Before querying EQ,
spatial, or LDAC on that same socket, the app consumes the remainder of the
burst. This prevents queued startup reports from satisfying those queries.
The fix passed the regression test and the owner’s first-connect hardware retest.

## Gesture v2

LibreBuds waits for a valid battery response and `AA 8B 01` before using the gesture v2 commands. Standalone gesture operations prime the session with the early `BA 02` read observed in the captures, followed by the `BA 01` state request if needed. A full refresh reuses its existing session and reads both sides automatically. It reads
both earbuds with `BA 8C side FF` and displays all four assignments for
each. Initial labels come from the reference action table. The APK offers
None and Play / pause for single tap on either side. It also offers Play /
pause and Previous track for left double and triple tap. Those are the
observed old and new values for those slots; only the changed direction
was captured for left double and triple tap. After writing, the app
re-queries the same side and checks the affected slot. Unknown actions and
assignments outside the editable set are displayed without an edit control.

A read-only sync runs when a remembered device is available on app launch or
return to the foreground. A failed initial socket connection gets one retry.
A completed startup burst can leave the case battery unavailable while the
app continues reading other settings. Other partial reads remain visible and
unreported fields stay unavailable. Automatic synchronization sends queries
only.

The Find Device captures establish start and stop acknowledgements for
both individual sides. They do not establish a firmware timer, a
ringing-state query, or whether a link loss stops the tone. Starting a tone
from LibreBuds remains pending evidence that its duration can be bounded
when Stop cannot reach the earbuds. Dynamic Sound and custom EQ need the
targeted evidence in the [capture guide](targeted-captures.md).

## Follow-up capture audit

The existing sound exchanges show an acknowledgement from `AA 92`, then
a separate `AA 91` report. Mode 01 carries a level byte. Modes 00 and 02 were
observed without a level byte. No explicit matching query or official mode
labels can be assigned from these logs. The gesture child replies `AA 8E`
show list counts and values, but a child write and its readback are missing.
The locator logs contain acknowledged start and stop packets; none records
a timeout or audible state after a disconnect. The custom EQ logs still
contain only labeled factory preset candidates. These gaps remain in the
[targeted capture procedure](targeted-captures.md).

Simulation scenarios use sanitized packet layouts. Passing simulation does
not promote capture-confirmed or reference-derived behavior to hardware
verification.

## Capture review

Work from the original local files or extract the snoop file from a bugreport
into a private temporary directory. In Wireshark or tshark, use the ACL
connection and L2CAP setup to identify the earbud sessions. Inspect SDP,
RFCOMM user-data channels, and ATT writes/notifications independently.
Compare the startup exchange with recordings where one setting changes at a
time. Record direction, relative ordering, framing, checksums if present,
payload length, expected values, and firmware. Use synthetic, anonymized
vectors for encoding and decoding tests, including split and coalesced reads.

BP1 Pro compatibility requires matching transport, framing, and semantics for
each feature. Reusing a codec requires evidence for both device profiles.
