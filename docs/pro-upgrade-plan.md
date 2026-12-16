# Pro upgrade: monetization plan

Agreed on 2026-11-16; updated on 2026-11-27, when the banner placements below were added and the
cut-off was decided. Implemented on `feature/pro-upgrade` (2026-11-27), not yet built or tested
on a device. Anything marked **Default** was chosen by Claude without being discussed and can be
changed.

## The decision in one paragraph

The app stays free with banner ads. A single one-time in-app purchase, "Pro", removes the ads and
unlocks a small set of trainer features. No subscription, no interstitial or other ad formats, no
feature packs. The core tool (live pitch, piano, recording, playback, range test) stays fully free.

## What is free and what is Pro

| Feature | Free | Pro |
|---|---|---|
| Live pitch graph, piano, cents meter, solfège names | Yes | Yes |
| Recording, playback, recordings list, notes, stars, audio sharing | Yes | Yes |
| Vocal range test | Yes | Yes |
| Built-in warm-ups | 3 | All 12 |
| Saved exercises of your own (the editor) | 1 | Unlimited |
| Playback speed | No (see existing users) | Yes |
| A–B loop | No (see existing users) | Yes |
| CSV export of pitch data | No (see existing users) | Yes |
| Banner ads | Shown | None |

- **Free warm-ups** (by id in `ExerciseTemplates.kt`): `builtin_five_tone`, `builtin_major_triad`,
  `builtin_fifth_leap`. The other nine are Pro (four were added on 2026-11-16: Descending 5-Tone,
  Broken Thirds, Major Scale and Long Tone).
- **Price:** USD 4.99, one-time, with Play's local pricing. Can be changed or discounted later.
- **Product ID:** `pro_unlock` (one-time, non-consumable). The code must match whatever is created
  in Play Console.

### Existing users keep three features

Playback speed, A–B loop and CSV export are already in the published 2.2.0 build, so people who
had the app before Pro launched keep those three for free. Everyone who installs after the cut-off
gets the locks, permanently.

- Rule: the app's first-install time on the device (`PackageInfo.firstInstallTime`) is before a
  cut-off constant.
- Once true, the result is saved as a flag in `AppPreferences`. Shared preferences are in Auto
  Backup, so the exemption usually follows the user to a new phone; with backup off, a reinstall
  makes them a new user.
- The exemption covers only those three features. Existing users still see ads and still need Pro
  for the other nine warm-ups and for more than one saved exercise.
- **Decided (2026-11-27):** the cut-off is 14 days after the production release date, so a staged
  rollout never takes a feature away mid-update (new installs inside that window also get the
  three features). It is the constant `PRO_LAUNCH_CUTOFF_MS` in `ProRules.kt`. **Set
  2026-12-16:** release date 2026-12-21, so the cut-off is 2027-01-04 00:00 UTC. One bundle
  (version code 8) goes to internal testing and is then promoted to production; if the release
  slips by more than a few days, the cut-off moves and a new build (version code 9) is needed.

### Rules decided against

- No cap on the number of recordings, and the range test is never locked.
- No pop-ups, countdowns or nagging. The upgrade screen opens only when the user taps a locked
  feature or picks Upgrade in the menu.
- No RevenueCat or similar, and no server-side purchase verification: Play ties the purchase to the
  Google account, which is enough for an app this size.

## More banner placements (added 2026-11-27)

Banners only, never interstitials. Besides the existing main-screen and Playback banners:

| Screen | Banner | Ad unit (`local.properties` key) |
|---|---|---|
| Recordings list | Pinned at the bottom, hidden while search is open | `ADMOB_RECORDINGS_BANNER_ID` |
| Exercise list | Pinned at the bottom | `ADMOB_EXERCISE_LIST_BANNER_ID` |
| Exercise result | Pinned at the bottom | `ADMOB_EXERCISE_RESULT_BANNER_ID` |

- Portrait only. In landscape these screens are too short to give up the height.
- Never on the exercise run, the piano-roll editor, the range test, the exercise setup, About or
  the upgrade screen: they are all buttons, keys and singing, and AdMob penalises ads that invite
  accidental taps.
- One ad unit per placement (Google's recommendation; it also gives per-screen reporting). Debug
  builds use Google's test banner ID.
- `ScreenBanner` in `BannerAds.kt`: a divider and an 8dp gap above the ad, its height reserved before
  it loads (no jump) and closed up again if nothing loads. A blank ad unit ID shows no banner
  instead of crashing.
- The exercise snackbar ("Deleted · Undo") sits above the banner, not over it.

## How it should behave

- **Locked features are visible, not hidden**, with a lock badge. Tapping one opens the upgrade
  screen.
- **Upgrade screen:** what Pro includes, the price as Play returns it in the user's currency, the
  line "One-time purchase. No subscription.", a buy button and a Restore purchase button.
- **Pro users get no ad code at all:** no banners, no consent form, no Mobile Ads start-up.
- **Buying takes effect at once:** banners disappear and locks open without restarting the app.
- **Offline:** the last known Pro state is cached, so Pro works without a connection.
- **Refund or revoked purchase:** Pro switches off the next time Play is asked.
- **Default:** if a user ends up over the free limit (a refund after saving several exercises), the
  exercises they have stay playable and editable; only creating more is blocked.
- **Default:** "Copy & edit" on a locked warm-up needs Pro, otherwise the one free slot would be a
  way round the warm-up lock.

## Implementation

Work on a new branch `feature/pro-upgrade` off `develop`. The usual rules apply: no Gradle in
Claude's terminal, the user builds and tests in Android Studio, commit only when asked and with
`--no-verify`, detekt limits kept by hand (120-character lines, at most 3 conditions in an `if`).

Before writing billing code, look up the current Play Billing Library version and its API in the
official docs rather than working from memory: the library changes between major versions and Play
only accepts recent ones.

### New files

1. **`ProRules.kt`** — pure Kotlin, no Android types, unit tested.
   - `FREE_WARMUP_IDS`, `FREE_SAVED_EXERCISES = 1`.
   - `isWarmupFree(id)`, `canCreateExercise(isPro, savedCount)`.
   - `isLegacyInstall(firstInstallTimeMs, cutoffMs)` and the `PRO_LAUNCH_CUTOFF_MS` constant.
2. **`ProStatus.kt`** — the one source of truth for the whole process.
   - `isPro: StateFlow<Boolean>`, started from the cached value in `AppPreferences` so Pro users
     never see an ad flash at launch.
   - `keepsPlaybackExtras: Boolean` (the existing-user flag, worked out once and saved).
   - `hasPlaybackExtras = isPro || keepsPlaybackExtras` is what the three playback locks read.
   - In `debug` and `screenshots` builds only: an override to switch Pro on and off without Play.
3. **`BillingManager.kt`** — wraps `BillingClient`.
   - Connect, then query existing purchases at startup and whenever the app returns to the
     foreground; update `ProStatus` and the cache from the answer.
   - Query the product's details for the localized price.
   - Launch the purchase flow (needs the Activity).
   - Acknowledge a completed purchase. Play refunds an unacknowledged purchase after three days.
   - Treat a pending purchase (slow payment methods) as not yet Pro, and say so on the upgrade
     screen.
   - Restore purchase is the same query, triggered by the button.
4. **`UpgradeScreen.kt`** — built as a full-screen dialog, not a navigation route. The exercises
   and the range test live inside `MainScreen` rather than in the `NavHost`, so navigating away
   would throw away their state (the same problem fixed for the range test in `4b0896c`); a dialog
   can open over any screen and leave it untouched.

### Changes to existing files

| File | Change |
|---|---|
| `app/build.gradle.kts` | Add the Play Billing dependency. Bump `versionCode` to 8. |
| `MainActivity.kt` | Skip `gatherConsent` and `MobileAds.initialize` when Pro is cached. `canShowAds` also requires not Pro, so `LocalCanShowAds` flips the moment a purchase completes. Start `BillingManager`. |
| `MainScreen.kt` | "Upgrade to Pro" entry pinned at the top of `SettingsMenu` (hidden for Pro). Pass an `onUpgrade` callback into `ExerciseScreen`. |
| `ExerciseScreen.kt` | `libraryActions.onSelect` on a locked warm-up opens the upgrade screen. `onNew` and both branches of `onDuplicate` check `canCreateExercise` first. Editing an existing exercise stays free. |
| `ExerciseLibrary.kt` | Lock badge on locked warm-up cards; a line under "My exercises" when the free slot is used. |
| `PlaybackScreen.kt` | `PlaybackLoopSpeedControls` takes a locked flag: the speed button, A, B and the loop toggle show a lock and open the upgrade screen instead of acting. A locked player always runs at 1× with no loop. |
| `RecordingsScreen.kt` | "Share pitch data (CSV)" shows a lock and opens the upgrade screen when locked. "Share audio (WAV)" and multi-select audio sharing stay free. |
| `AboutScreen.kt` | Show whether Pro is unlocked, and a Restore purchase button. |

### Tests

Unit tests for `ProRules.kt`: which warm-ups are free, the saved-exercise limit at 0, 1 and more
with and without Pro, and the existing-user rule either side of the cut-off.

### How it was built (2026-11-27)

- Play Billing Library **9.1.0** (`com.android.billingclient:billing`), the latest on 2026-11-27.
  PBL 7 and older are no longer accepted by Play; 8 and 9 are.
- The upgrade dialog is hosted once in `MainActivity` and opened from any screen through the
  `LocalProAccess` CompositionLocal (also used by every lock), instead of passing `onUpgrade`
  callbacks down. Recordings and Playback are separate navigation routes, so this reaches them too.
- The debug override is a four-way switch in the settings menu (debug and screenshots builds
  only): real purchase state, free new install, free install from before Pro, and Pro.
- `AppPreferences` keys: `ProUnlocked` (cached purchase), `KeepsPlaybackExtras` (existing-user
  flag, only ever written as true), `DebugProMode`.

### Suggested order

1. `ProRules.kt` with tests, `ProStatus.kt` with the debug override.
2. The locks and the upgrade dialog, driven by the debug override, so everything can be checked in
   Android Studio before billing exists.
3. Removing ads for Pro.
4. `BillingManager.kt` and the real purchase flow.
5. Internal-track testing, then the listing rewrite and release.

## What only the developer can do (Play Console)

- Set up a payments profile, if there isn't one.
- Create the one-time product `pro_unlock` at USD 4.99.
- Add your own Google account as a licence tester so test purchases aren't charged.
- Upload a build that contains the billing library to the internal testing track.
- Choose the release date, which sets the existing-user cut-off.
- Rewrite the store description: it predates the range test and the exercises, which are what make
  Pro worth buying. The listing stays "Free" and gains an "In-app purchases" label automatically.

## To verify at implementation time

These were said from memory during the discussion and not checked:

- ~~Whether a purchase can be tested from a build installed straight from Android Studio.~~
  **Checked 2026-12-04** against developer.android.com/google/play/billing/test: yes, for licence
  testers, even a debug-signed build, as long as the package name matches (the debug build has no
  suffix, so it does), the product is active, and the app is on at least one Play track.
- Google's service fee (believed to be 15% on the first USD 1M a year after enrolling in that
  programme).
- That 2.2.0 (version code 7) is the version rolled out on Play. The bundle was built on
  2026-09-28 and contains the three features; the store description was last updated around 2.0.0
  and doesn't mention them.

## What is published, for reference

Worked out on 2026-11-16 from the store description and the git history.

| Status | Features |
|---|---|
| In the store description, so certainly live | Live pitch graph, piano, portrait and landscape, volume threshold, label/grid/dot toggles, scroll speed, recording, playback, recordings list |
| In the 2.2.0 bundle built 2026-09-28, not in the description | Range test, cents meter, solfège, recording notes, share and CSV export, playback speed, A–B loop, background recording |
| Added after that bundle, so not published | Exercises and scoring, the exercise editor, graph colours dialog, recordings search/sort/batch select, interrupted-recording recovery, the 2026-11-16 review fixes |
