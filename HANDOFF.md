# Plane Catcher (Blip) handoff

As of Nov 30, 2026. The shareable version with an architecture diagram is the
[Plane Catcher (Blip) handoff doc](https://claude.ai/artifact/TEma6DTQnxgmt331S3Wf6X).
`README.md` has the full feature-to-file table and `CLAUDE.md` the working rules.

## Where things stand

Blip is feature-complete for the final version on two open pull requests. Version 1.2.0 builds green in CI.
One real bug (R37) is left to fix. Nothing has been merged to the default branch since the 1.0.0 mockup redesign.

| Version | What it adds | Where it lives |
| --- | --- | --- |
| 1.2.0 | Radar Night UI: black and amber theme, bottom tabs Radar, Map, Hangar, Me, radar home screen, Sunlight mode, gold halo on Legendary | PR #2 |
| 1.1.0 | Final-version rules: 3 h / 24 h jump cooldowns, Uncommon tier and new point values, +25 new-type bonus, duplicate milestones, Caught xN, live speed and heading, spend 250 points to recharge a jump, versioned APK names, one shared signing key | PR #1 |
| 1.0.0 | Redesign to match the class presentation mockup, plus progression, sounds, practice catch and map jump | Default branch |

Version 1.1.0 was tested over ADB on a Pixel 7a on Nov 30, 2026. The 1.2.0 UI has only been checked by CI so far.

## Architecture

```
app/ui        Compose screens: home/ (Radar, Map, Camera, JumpSheet, PlanePopup), quiz/, collection/ (Hangar,
              PlaneDetail), nav/AppNav (bottom tabs), progress/, settings/, onboarding/, theme/
  | calls
app/domain    RadarTracker (polls every 30 s, 60 s back-off), CatchManager (quiz gate, 1 h lock, saves catch and
              points), JumpManager (3 h jump, 24 h or 3 h cooldown, 250-point recharge); service/RadarService, notify/
  | calls
app/data      PlaneRepository + remote/AdsbApis (adsb.fi, adsb.lol fallback), PlanespottersApi (photos);
              local/ Room (catches, quiz locks, plane cache); prefs/ DataStore (jump, settings);
              location/LocationSource (GPS, mock detection); time/TrustedClock (server Date headers)
  | calls
core/         Pure Kotlin, unit-tested: rules/ (GameRules, LocationJump, QuizLock), quiz/, model/Tier,
              tier/TierTable, progress/ (Scoring, Levels, challenges), radar/, geo/
```

Hilt wires it together in `di/AppModule.kt`. App paths are under `app/src/main/java/com/planecatcher/`.

- Game numbers: `core/src/main/kotlin/com/planecatcher/core/rules/GameRules.kt` and `core/.../model/Tier.kt`.
- Tier per aircraft type: `app/src/main/assets/tiers.json` (no code change needed).
- Theme and colours: `ui/theme/Theme.kt`; fonts in `res/font/` (Rajdhani headings, Nunito body).

## Build and install

- **CI:** `.github/workflows/android.yml` runs `:core:test`, builds the debug APK, checks version, signing key and
  feature text, and uploads `PlaneCatcher-<version>-debug-apk`. Latest PR #2 build: run 46516530930 (1.2.0).
- **Local:** Android Studio Ladybug+ or SDK 35 with JDK 17. `./gradlew :core:test`, `./gradlew :app:assembleDebug`
  gives `app/build/outputs/apk/debug/PlaneCatcher-<version>-debug.apk`. Cloud Claude sessions can't reach
  Google's Maven, so they build through CI.
- **Signing (R41):** every build is signed with `app/signing/debug.keystore` (passwords `android`, alias
  `androiddebugkey`), so updates install in place and keep the collection. CI fails on any other signer.
  Not for a Play Store release. A phone with a pre-R41 build needs one uninstall, which wipes its catches.
- **Versions:** bump `versionCode` and `versionName` in `app/build.gradle.kts`; the APK and CI download carry it.
- **One-step install (R49):** with the phone on Wireless debugging (or USB), run
  `powershell -File tools\install-latest.ps1` on the laptop. It finds the phone, downloads the newest passing
  push build with `gh`, installs it in place and opens the app. Add `-Branch <branch>` to pick a branch; it refuses
  to downgrade and says so.
- **ADB over Wi-Fi** (Android 11+, same network):
  1. Developer options (tap Build number 7 times), then Wireless debugging on.
  2. Pair device with pairing code, then `adb pair <ip>:<pairing-port>` and the 6-digit code.
  3. `adb connect <ip>:<port>` with the port on the Wireless debugging screen.
  4. `adb install -r PlaneCatcher-1.2.0-debug.apk` (on `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, `adb uninstall com.planecatcher` first).
  5. `adb shell dumpsys package com.planecatcher | grep versionName`.

  Use a Location Jump to get planes indoors; mock-location apps block catching.

## Changing tiers without a release (R25)

Edit `app/src/main/assets/tiers.json` on the default branch and **raise its `version`**. Phones download it
(at most every 12 hours, on app start) from raw.githubusercontent.com and use it if the version is higher than
what they have. The same file ships in the next APK.

## Jump passes on Google Play (R9)

`data/BillingRepository.kt` sells a consumable product `jump_pass_3` (3 passes; a pass skips a jump cooldown).
To turn it on: create a Play Console developer account, upload a release-signed build (the shared debug key
can't be used on Play), create the in-app product `jump_pass_3` with a price, and install from a Play testing
track. Until then the jump card says the store isn't available.

## Friends, leaderboard and cloud backup (R12, Firebase)

Code: `data/social/SocialRepository.kt`, `ui/social/SocialScreen.kt` (Me > Friends). It switches on when
`app/google-services.json` exists (committed, or from the `GOOGLE_SERVICES_JSON` Actions secret). Setup:
1. console.firebase.google.com: new project, add an Android app with package `com.planecatcher`, download
   `google-services.json`.
2. Authentication > Sign-in method: enable Email/Password.
3. Firestore Database: create it, then paste `firestore.rules` into the Rules tab and publish.
4. Put the file in `app/` (or in the secret) and rebuild. Without it the Friends tab says it isn't set up.

## Tracker and R-numbers

All work lives on the [Plane Catcher Tracker](https://claude.ai/artifact/5Le126LpdS2ueZfXCT9dUU). Reuse it, never make a second.

- Items are R1, R2, ... (R41 so far); sub-items R12.1. Cite them in commit subjects (`R37: ...`) and code comments.
- Statuses: Not working, New, Needs you, Building, Built awaiting deploy, Live test it, Live, Finished. Only the owner marks Finished.
- Data: shared db collection `items`, doc ids `r1`, sub-items `r12-1` with `parent`. See `TRACKER_SETUP.md`.

## Pull requests and merge order

The default branch is `claude/new-session-qnxx0e`, not `main`. Merge PR #1 first, then PR #2.

| PR | Branch into base | Version | CI | Status |
| --- | --- | --- | --- | --- |
| #1 Final version (R1-R8, R14, R15, R27, R28, R41) | `claude/project-thread-fljtyw` into default | 1.1.0 | Green at b7c8023 | Open, tested on phone |
| #2 Radar Night UI (R29-R36) | `claude/project-thread-ilwy81` into PR #1's branch | 1.2.0 | Green at 6c054e1 | Open, not yet on a phone |

PR #2 already contains R41. After PR #1 merges, retarget PR #2 to the default branch and merge it.
Before merging PR #2, run the "You still test" checks on R30-R36.

## Open bugs and decisions

| Item | Problem | Where to look |
| --- | --- | --- |
| R37 | After a jump ends, a pop-up can still offer a plane at the jump airport, and catching it saves it as caught from home | Likely a pop-up queued before the jump ended: `ui/home/HomeViewModel.kt`, `domain/CatchManager.kt` (a guess, not traced) |
| R38 | "Finding your location" gives Windows instructions on Android | `ui/home/RadarParts.kt` line 219 |
| R39 | Some planes show a type code (B712, E550, SR20), no photo; E550 rated Common | `core/catalog/AircraftCatalog.kt`, `assets/tiers.json` |
| R40 | Jump recharge spends 250 points with one tap; needs a confirm | `ui/home/RadarParts.kt` |

Owner decisions: **R9** paid jumps (Play Billing, mock-up, or leave out), **R12** social features and a backend
(Firebase is quickest), **R13** what "local events" means (airshows or in-app timed events).

## Next steps

1. Fix R37 (plus R38, R40) on PR #1's branch, then merge PR #1 into PR #2.
2. Install 1.2.0 on the phone and run the R30-R36 checks.
3. Merge PR #1, retarget and merge PR #2.
4. Start what the owner marked "start this": R17 flight routes, R18 stats screen, R19 share card, R21 quiz hint, R22 widget. R1.1 asks to start R1, which is already live, so ask.
5. Later: R16 test mode, R20 export/import, R23 accessibility, R24 app-layer tests, R25 remote tiers.json.
6. Still to check on a phone: R5 milestone bonus, R10 sounds, R11 background alerts, R15 quiz after plane leaves.

House rules: one tracker item per change, the version in every APK name, a QR code with any APK download link.

## Class documents

In the project files: the Android outline PDF, Project Plan, Technical Systems Statement, "Features to add to Final
Version" (source of R3-R13), the "3-5 page summary" (source of R1, R2, R14-R16), the two class presentations,
the mural board, the app icon, and QR codes for the 1.1.0 and 1.2.0 APKs.
