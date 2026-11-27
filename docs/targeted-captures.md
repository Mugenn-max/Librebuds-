# One capture session for the remaining EP10 Pro questions

1. Use the official Baseus app with both earbuds awake. Write down the
   current ANC, EQ, spatial, Low Latency and LDAC settings so you can
   restore them. Start Bluetooth HCI logging before opening the app.
2. Keep a numbered list of actions and approximate times. Pause three
   seconds after each change. After a change, leave that page and reopen
   it to include any settings reads. Mark any control that is absent or
   disabled. A single log with notes is enough.

## Priority for new evidence

1. Dynamic Sound needs named Normal, Bass Boost, and Dynamic Balance
   transitions and a state report for each supported intensity. The current
   capture identifies a three-level mode without proving its app label.
2. Complete gesture editing needs the menu choices and verified writes
   for each side and layout, including the ambient-sound submenu.
   Existing readback and supported edits need no repeat capture.
3. Earbud custom EQ needs a labeled eight-band write, real gain bounds
   and steps, and an independent readback check. The local curve editor
   and seven factory presets need no repeat capture.
4. Audible Find Device needs timed and audible observations of stop,
   leaving the screen, closing the app, and disconnection. The logged
   acknowledgement alone cannot verify that a tone ended.
5. LDAC compatibility needs targeted ANC and Dynamic Sound transitions
   while enabled. Existing spatial and Low Latency commands need no
   repeat capture unless they show a new failure on the test device.
6. Device-side rename needs evidence that the name changes outside the
   official app. Capture the reset confirmation wording only. A destructive
   reset is a separate, optional decision for the first release.

## A. Gesture choices

3. Open Gestures. For each earbud, open Single tap, Double-tap, Triple-tap
   and Tap and hold. Capture a screenshot or write down the exact options
   and the current assignment for each menu.
4. For each gesture, select each available action that LibreBuds does not
   yet offer for that earbud. Record the side, gesture and chosen label,
   then reopen the page before selecting the next one. Include Next Track
   and ambient sound control where offered. If ambient sound control
   has a submenu, change one option at a time and record each label.
5. Restore the original gesture assignments. Call controls need no test.

## B. Dynamic Sound, custom EQ and compatibility

6. With LDAC and spatial audio off, set Dynamic Sound to Normal. Switch to
   Bass Boost and apply each displayed intensity in order. Repeat for
   Dynamic Balance. If one mode has no intensity control, note that.
   Return to Normal. Record whether EQ selection changes at any step.
7. Open a new custom EQ profile. Set it flat, save, leave the page, and
   reopen it. Change only 100 Hz to the smallest available positive gain
   and save. Repeat with its maximum and minimum. For each save, note the
   exact displayed dB value. Then change a different band, leaving the
   first alone, and reopen the page. This distinguishes per-band fields.
8. Close the official app, reconnect, and reopen the custom curve. If a
   second phone is available with a fresh app session, connect it and
   open the curve without editing. Record which name, selected preset and
   individual gains appear on each phone. This helps distinguish values
   stored in the earbuds from values stored by the first phone.
9. With LDAC off, select a known factory EQ preset, then Music spatial
   audio. Reopen EQ and record its active preset. Start an EQ change and
   cancel the spatial conflict dialog. Repeat and confirm. Record the
   final spatial mode and EQ selection. Repeat with Cinema if its
   behavior differs.

## C. Low Latency and LDAC

10. Skip this step unless LibreBuds shows a new Low Latency failure. If
    it does, use the official app with LDAC off, toggle Low Latency on and
    off, and note the switch position after reopening and reconnecting.
11. Set a known ANC profile, turn Low Latency Mode on, and select a
    spatial mode. Enable LDAC and allow the earbuds to reconnect. Record
    the reported ANC profile, spatial mode and Low Latency setting.
12. With LDAC on, record which Normal, Transparency, Adaptive, Indoor,
    Outdoor, Commuting and Customizable options remain selectable. Try
    each that the app allows, one at a time, and note any rejection and
    the reported state after reopening. Do the same for the Dynamic
    Sound profiles. Disable LDAC and note which settings return. Restore
    the original settings.

## D. Audible Find Device

13. Remove both earbuds before ringing. Start Left, confirm which bud
    sounds, and tap Stop. Repeat for Right. Note whether the tone stops
    audibly. If the app offers Both, record that separately.
14. Start one side and watch for a timer. If the tone has not stopped
    by 20 seconds, use Stop. Record whether stopping was automatic or
    manual and the elapsed time.
15. Start again, then leave the Find Device screen after three seconds.
    Record whether the tone stops. Repeat while closing the official
    app. Reopen it to stop the tone if needed.
16. Start again, turn Bluetooth off after three seconds, and note
    whether the tone stops. Restore Bluetooth promptly, observe what
    reconnecting does, then use Stop if needed. If sound continues,
    place the earbuds in the case and close it. Record that result
    too. An audible check matters because the packet only acknowledges
    the command.

## E. Device information and naming

17. Open the official device-information page and record the firmware
    version for each earbud, if shown. LibreBuds already has the version
    packet, so this is a display cross-check.
18. If the official app offers rename, choose a neutral temporary name
    such as "Earbuds test". Check the name in Android Bluetooth
    settings, then close and reopen the official app. Record which
    screen changed, and restore the original name.
19. If you see Restore defaults, note its exact wording and what the
    confirmation says will be erased. Cancel the dialog. Leave reset
    execution for a separately approved test.
20. Stop the capture. Share the local path and your numbered notes.
    Keep the raw log outside the repository. Avoid including personal
    names, addresses, or unrelated screenshots in the notes.
