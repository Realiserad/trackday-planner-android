# Trackday Planner – specification

Android app that helps a motorcycle road racer plan when to switch tyres during a trackday.

Two kinds of tyres are used on track:

- **Rain tyres** – when the track is wet
- **Slicks** – when the track is dry

## Finding a trackday

The app uses the current date and the phone's location to search for a trackday. 
If the time is 5 PM or later, it searches for trackdays on the next day instead.

Trackdays are saved on the phone, and can also be kept on pr.pico.sh (see
[Storing trackdays on pr.pico.sh](#storing-trackdays-on-prpicosh)); there is no other online trackday database.
A saved trackday is found if it is on the search date and within 50 km 
of the phone. If the location isn't available or isn't allowed, every
saved trackday on that date is shown.

The home screen shows the search result under **Current trackday**. Below it, the other saved trackdays from today
onwards are listed under **Upcoming trackdays**, soonest first, in a list that scrolls on its own while the current
trackday stays in place. Each trackday shows its date, the time of the first session and, for the current trackday,
the distance from the phone.

## Creating a trackday

If no trackday is found, the racer can create a new one with these settings:

- Track – one of the built-in tracks, picked from a list. The trackday is named after the track.
- Date (defaults to the search date)
- Groups, in running order (e.g. green, blue, red)
- Length of each session (e.g. 15 minutes)
- Pause between sessions (e.g. 10 minutes)
- Number of sessions per group
- Time of first session (e.g. 9 AM)
- Lunch (yes, no), its time (e.g. 1 PM) and its length (default 60 minutes)

Saved trackdays can be edited and deleted.

## Storing trackdays on pr.pico.sh

Trackdays are always saved on the phone. They are also kept in a patch request on
[pr.pico.sh](https://pr.pico.sh), a public patchbin that anyone can read, written `{repo}:{slug}` (letters,
digits, `-` and `_`, and `/` in the slug; no dots, as pr.pico.sh reads `.2` or `.patch` at the end of a slug as a
revision or a format). The patch request is the sync location in the settings. Until the racer changes it, it is
`trackday-planner:official` in release builds (the ones published, see [Releases](#releases)). In debug builds it is the one in `sync-location.txt` in the project when the app was built,
or `trackday-planner:test` if that file is missing or empty. If the sync location is cleared, the trackdays are only
on the phone.

- Each trackday is a JSON document of its own, `trackdays/<id>.json`, with the same fields as on the phone.
- Every change is one commit: creating, editing and deleting a trackday, and selecting a group. The subject says
  what changed, e.g. "Add trackday Mantorp Park on 2026-06-01", "Update trackday …", "Delete trackday …" or
  "Select group Red for Mantorp Park on 2026-06-01", and the message has a unique `Change-Id`, as pr.pico.sh drops
  a patch that is identical to another one in the same patchset. Saving a trackday without changing it makes no
  commit.
- The commits are pushed over SSH as a patchset in the format of `git format-patch`, starting from an empty
  repository and with the commit ids git gives them. Each push is a new revision holding the whole history, so
  `ssh pr.pico.sh pull {repo}:{slug} | git am` in an empty repository gives the trackdays and their history.
- The app connects with an SSH key built into the app, so every install is the same user on pr.pico.sh, and only
  accepts pr.pico.sh's own host key. Anyone can push to a patch request, so the app only reads the latest revision
  pushed with its key; revisions pushed by others are ignored.

**Loading.** The trackdays are loaded from the patch request when the app starts, when returning to the app and
when the sync location is changed in the settings, and replace those on the phone. While they load, "Loading
trackdays from pr.pico.sh…" and a progress bar are shown on the home screen. If loading fails, the trackdays saved
on the phone are shown, with the reason and a "Try again" button. If the app has never pushed to the patch
request, the trackdays on the phone are first pushed there, one commit each, creating the patch request if it
doesn't exist.

**Changing.** A change is made to the trackdays as they are in the patch request when the change is saved (they
are loaded again first) and pushed as one commit. While it is pushed, the save button, or the delete button in the
dialog asking whether to delete, shows a spinner, and the group buttons can't be used. If the change can't be
pushed (e.g. without a connection, or when pr.pico.sh's limit of 10 pushes per minute for all its users is
reached), nothing is changed and a "Not saved" dialog says why.

## Selecting a group

When a trackday is found or created, the racer selects his/her group. The choice is saved with the trackday.

## Calculating the schedule

The groups take turns on track in the order they were entered, with the pause after every session. With
three groups, 15-minute sessions and 10-minute pauses starting at 9:00, the first group runs 9:00–9:15,
10:15–10:30, and so on.

Lunch starts at the lunch time. A session that would run past the lunch time waits until after lunch, and the
track is empty until lunch starts. After lunch, the next group in turn goes out straight away. The whole
day must finish before midnight.

## Determining a wet track

Use the weather report from yr.no (the MET Norway API) to decide which sessions have a wet track:

- In the Nordic countries, use the radar nowcast where available. It has 5-minute steps and reaches about
  2 hours ahead.
- After that, use the forecast. It has 1-hour steps for the first 2–3 days, then 6-hour steps, up to about
  9 days ahead.
- A session has a wet track if the rain reaches the **rain threshold** (default 0.5 mm/h) during the session,
  or if the track is still wet from earlier rain when the session starts. The racer can change the threshold.
  Lighter rain than the threshold doesn't wet the track.
- Sessions with no weather data (too far ahead) are shown as "No forecast".

The weather report is fetched when the trackday is opened (also when returning to the app) and again every
5 minutes while it is shown. While an update loads, the previous report stays on screen, and if the update
fails the previous report is kept. A red refresh button then appears in the top bar to show that the report is
old; tapping it tries again, and a red spinner takes its place while it loads. The button disappears as soon
as an update succeeds. Only when there is no report yet is a loading indicator, or an error with a
"Try again" button, shown below the trackday.

### Drying time

There is no universal motorsport equation for track drying time, so it is modelled with a simplified
**Penman evaporation equation** adapted for asphalt, with empirical coefficients for a motorcycle trackday
(narrow contact patches displace very little water, and damp patches pose a major highside risk). The time
for the track to go from wet to **safe for slicks** is

$$T = \frac{D_{\text{eff}}}{E_{\text{rate}}} \times 60$$

where $T$ is the drying time (minutes), $D_{\text{eff}}$ the effective water depth on the asphalt (mm) and
$E_{\text{rate}}$ the evaporation rate (mm/h).

**Effective water depth.** Tracks are cambered so water drains off the edges, and the asphalt macro-texture
holds at most a film of about 2 mm before runoff equals rainfall. After $R$ mm of rain:

$$D_{\text{eff}} = \min(R, \; 2.0) + \max(0, \; (R - 2.0) \times 0.05)$$

The second term is slow drainage and puddles at the bottom of hills and in flat braking zones after heavy rain.

**Evaporation rate.** Driven by sun heating the dark asphalt, air temperature, and wind breaking up the humid
layer above the track:

$$E_{\text{rate}} = (0.015 \times T_{\text{air}} + 0.08) \times (1 + 0.12 \times V_{\text{wind}}) \times S_{\text{factor}} \times M_{\text{traffic}}$$

- $T_{\text{air}}$ – air temperature in °C. The model is only valid above 0 °C; colder is treated as 0 °C.
- $V_{\text{wind}}$ – wind speed in km/h.
- $S_{\text{factor}}$ – 1.8 in direct sun (dark asphalt is often 10–20 °C warmer than the air), 0.7 when
  overcast or dark. It counts as sunny when the yr.no weather symbol is clear sky or fair weather in daylight.
- $M_{\text{traffic}}$ – 1.15 while bikes are circulating (any group's session), 1.0 on an empty track (pauses,
  lunch, before and after the day). Unlike cars, bikes barely pump water off the line, and riders avoid wet
  patches.
- If the relative humidity is 85 % or more, the air is close to saturated: drying takes 1.5 times as long.

Temperature, wind, humidity and sun come from the yr.no forecast. Because the weather changes during the day,
the water on the track is followed in 5-minute steps: rain adds water as above, and the rest of the time it
evaporates at the current rate.

**Worked example.** Sun, 22 °C, 15 km/h wind, 4 mm of rain, bikes circulating:
$D_{\text{eff}} = 2.0 + (4.0 - 2.0) \times 0.05 = 2.1$ mm,
$E_{\text{rate}} = 0.41 \times 2.8 \times 1.8 \times 1.15 \approx 2.38$ mm/h,
$T = 2.1 / 2.38 \times 60 \approx 53$ minutes.

**Caveat.** A dry racing line can appear in 30 minutes, but on a motorcycle, crossing a single damp patch at
full lean on slicks causes a crash. Riders on street-oriented hypersport or sport-touring tyres can go out much
earlier than riders on pure race slicks.

## Showing the tyres

At the top of the trackday, the title bar (back, navigate, edit and delete) and the track name and date are shown
on top of a photo of the track, darkened at the top and bottom so the icons and text are readable. Navigate
starts turn-by-turn navigation by car from the phone's location to the trackday's location in Google Maps, or
in another navigation app if Google Maps isn't installed. If no app can navigate, driving directions on Google
Maps are opened as a web link instead, and if nothing can open that either, a message says that no app for
navigation was found. The photos show
the track itself in a wide view, not individual bikes, cars or the paddock. The photo belongs to the built-in
track within 3 km of the trackday; Falkenbergs Motorbana, Gelleråsen Arena, Kinnekulle Ring (a drone shot),
Mantorp Park, Padborg Park, Rudskogen Motorsenter and Sturup Raceway have photos of their own. Trackdays
elsewhere, and built-in tracks without a photo of their own, get a neutral close-up of asphalt and a red-white
kerb that doesn't look like any particular track. The photos are bundled with the app; apart from the
Kinnekulle photo, supplied by the developer, they are freely licensed photos from Wikimedia Commons. The photo
scrolls away with the sessions.

Show the racer's sessions in order, with the time of each, which tyres to use, the heaviest rain
expected and the weather (sun or clouds and the temperature). Show lunch in its place, with the **lunch icon**: coffee (☕, default), meat (🍖), soup (🍲) or salad (🥗). The
racer can change the lunch icon in the settings. Mark where the racer has to switch tyres, and on the day itself, mark
the next session and show when it starts, on the same line as the session number (e.g. "Session 3 · in 2 hours"): while it runs, the minutes left until it ends, rounded up (e.g. "5 minutes
left"), otherwise the time until it starts, in minutes
if it is less than an hour away (e.g. "in 10 minutes"), else in whole hours, rounded (e.g. "in 2 hours"). Sessions and lunch that are already over are not shown; if a switch is needed after the last
finished session, it is still marked before the first session shown.

E.g.

```
Rain
Rain
Sun
Lunch
Sun
Sun
Sun
```

## Settings

The settings button on the home screen opens the settings on a screen of their own: the language, the theme, the rain
threshold, the lunch icon, the session reminder and the sync location, each in a card of its own with rounded corners. The sync location
card, titled "Sync location", has only a text field labelled "repo:slug" holding the patch request on pr.pico.sh
the trackdays are kept in. A change is saved as soon as it is made, and the back button returns to the home
screen. A rain threshold that isn't a number above 0, or a sync location that isn't written as `{repo}:{slug}`, is
marked as an error and not saved. An empty sync location keeps the trackdays only on the phone.

The **theme** card, below the language, has three choices: "Dark theme", "Light theme" and "Use phone setting"
(the default), which follows the phone's dark mode. The choice applies to every screen of the app, including
the status and navigation bar icons, as soon as it is made. On Android 12 and later the colours follow the
phone's wallpaper (Material You) in both themes. The tyre colours (rain, slicks, no forecast, lunch) and the
group colours are the same in both themes.

The **session reminder** card, below the lunch icon, has a switch, off by default. When it is on, the phone beeps
and vibrates three times (at the same time) 5 minutes before each of the racer's sessions, and 15 minutes before
the racer's first session after lunch, on every saved trackday where a group is selected. The reminders go off
even when the app is closed, the screen is off or the phone has been restarted. The beeps use the alarm volume, so
they are heard even when the phone is on silent. The reminders follow the trackdays as they are on the phone: when
a trackday is created, edited, deleted or loaded from pr.pico.sh, or another group is selected, the reminders
change with it. A reminder is skipped if its session has already started (e.g. when the phone was off).

The reminders need the phone's permission to schedule exact alarms ("Alarms & reminders"), which the racer gives
in the phone's settings. If it isn't given when the switch is turned on, the app opens that setting. If the racer
returns without allowing it, the switch stays off and a toast says "Permission to schedule alarms needed for this
feature to work.". If the permission is taken away later, the reminders still go off, but may be several minutes
late.

In the top-right corner of the settings are two icon buttons, **Licenses** (a document icon) and **About** (an
info icon).

**About** opens a dialog with the app's icon at the top, as a circle like on the home screen, followed by the name
of the app ("Trackday Planner"), "Version" followed by the version name (e.g. "Version 1.2.3") and "Developed by
Bastian Fredriksson". It has two buttons: **Open on GitHub**, on the left, opens the page of the release tag on GitHub
(`https://github.com/Realiserad/trackday-planner-android/releases/tag/v1.2.3`) in the browser, and OK, on the right, closes
the dialog.

**Licenses** opens the licenses on a screen of their own, each in a card with rounded corners, and the back
button returns to the settings:

- Weather data: the forecasts and radar nowcasts from MET Norway (yr.no), under NLOD 2.0 and CC BY 4.0.
- Track locations: the built-in tracks' coordinates from OpenStreetMap, © OpenStreetMap contributors, under
  ODbL 1.0.
- Track photos: for each photo from Wikimedia Commons, the track, the photographer and the license (e.g.
  "Falkenbergs Motorbana: Green Yoshi, CC BY 3.0"), and the same for the generic photo as "Other tracks".
- Open-source libraries: the libraries in the app (Jetpack Compose, AndroidX Activity, Core and Lifecycle, the
  Kotlin standard library and kotlinx.coroutines), under the Apache License 2.0, and under other licenses, JSch
  (BSD 3-Clause License) and Bouncy Castle (MIT License).

# Languages

The languages "Svenska" and "English" are supported. The app uses the phone's language setting, but the racer can change it in the settings.

# Releases

The app is published in its own F-Droid repository on GitHub Pages, so that it can be installed and kept up to date
with Droid-ify (or any other F-Droid client), and as an APK on each GitHub release.

- Repository: `https://realiserad.github.io/trackday-planner-android/repo`
- Fingerprint of the repo signing key: `AA9D5E3A0668BE834D2957CC0E2F442DF9C4577474FB10DE5655657F204C0B40`
- SHA-256 of the APK signing certificate: `BE7491BB94050084740DA6A43AC604C7DD52971F9F07C6C9F838726E8979F028`

The version name `MAJOR.MINOR.PATCH` and version code `MAJOR*10000 + MINOR*100 + PATCH` (minor and patch below 100)
are set in `app/build.gradle.kts`. A release is the tag `v` followed by the version name (e.g. `v1.2.3`). Pushing it
runs the release workflow (`.github/workflows/release.yml`), which:

1. checks that the tag matches the version, that the version code follows from the version name and that the
   changelog of the version code exists,
2. runs the unit tests and builds the release, signs the APK with the developer's key and attaches it to the GitHub
   release of the tag, as `trackday-planner-<versionName>.apk`, with release notes written by
   `scripts/create-changelog.fish` from the Conventional Commits since the previous tag (bug fixes, new features,
   performance improvements, dependency updates and breaking changes, each linking to its commit),
3. runs the F-Droid repo workflow (`.github/workflows/fdroid-repo.yml`), which puts the APKs of every GitHub release
   in the repository with fdroidserver (`scripts/build-fdroid-repo.sh`, configured in `fdroid/`), signs it with the
   repo key and publishes it on GitHub Pages. It can also be run by hand, to publish changes to the store listing.

The store listing (title, short description of at most 80 characters, full description, icon and phone screenshots)
and the changelog of each version code are in `fastlane/metadata/android/`, in English and Swedish. The icon is only
in `en-US`, which is used for every language.

There is no web page for the repository, only the repository itself. The QR code `fdroid/qr.png` holds the link
`https://fdroid.link/#https://realiserad.github.io/trackday-planner-android/repo?fingerprint=…` (with the
fingerprint above). Scanned with Droid-ify's QR code scanner (under Repositories), it opens the "add repository" screen
with the address and fingerprint filled in. Scanned with the phone's camera, it opens fdroid.link in the browser, whose
"Add to F-Droid" button does the same. It is not an `fdroidrepos://` link, because Droid-ify's scanner can't read
those. The README shows the QR code and explains how to install the app.

The APK signing key and the repo signing key are kept out of git, in the GitHub Actions secrets `APK_KEYSTORE`,
`APK_KEYSTORE_PASSWORD`, `REPO_KEYSTORE` and `REPO_KEYSTORE_PASSWORD`. They must never change: Android only updates
an app signed with the same key, and Droid-ify rejects a repository whose key doesn't match the fingerprint.

The private SSH key for pr.pico.sh is kept out of git, in `pico-key.txt`, which the build requires. The release
workflow writes it from the secret `PICO_PRIVATE_KEY` before building, along with the commit hash.
