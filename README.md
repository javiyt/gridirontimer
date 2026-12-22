# GridironTimer

## A professional-grade countdown timer application for American Football Referees on Wear OS

GridironTimer is a specialized smartwatch app designed to simplify and streamline the timing requirements of American Football referees. Instead of juggling multiple stopwatches or manual timers, referees can now manage all required countdowns directly from their wrist using a single, intuitive interface.

---

## Table of Contents

- [Overview](#overview)
- [Key Features](#key-features)
- [How It Works](#how-it-works)
  - [The Timers](#the-timers)
  - [Game Modes](#game-modes)
  - [Controls & Buttons](#controls--buttons)
  - [Smart Battery Management](#smart-battery-management)
- [Installation on Wear OS Device](#installation-on-wear-os-device)
- [Watch + Phone Pairing (Match History Sync)](#watch--phone-pairing-match-history-sync)
- [Troubleshooting](#troubleshooting)

---

## Overview

American Football referees need to track multiple timers during a game, each with specific purposes and durations. GridironTimer consolidates all of these critical timing functions into a single, easy-to-use Wear OS application that lives on your wrist.

Whether you're managing the official game clock, monitoring the offense's play clock window, or tracking a timeout, GridironTimer provides fast, reliable timing with clear visual feedback so you can focus on the game, not the timepiece.

---

## Key Features

- **Dual Game Modes**: Support for Flag Football (20-minute halves with 25-second play clocks) and Tackle Football (12-minute quarters with 40-second play clocks)
- **Halftime & Period Tracking**: The game clock follows each half (Flag) or quarter (Tackle) and always shows which period is in progress. A configurable halftime clock opens automatically after the first half (Flag) or the second quarter (Tackle).
- **Multiple Concurrent Timers**: Run the game clock, play clock, and timeout simultaneously
- **Custom Timer Duration**: Adjust flag and tackle game durations, the halftime clock, and the timeout to suit your league's rules
- **Settings Are Remembered**: Your configured durations and display preferences are saved and survive Wear OS reclaiming the background process
- **Quick-Start Controls**: One-tap access to the most common timer operations
- **Clear Visual Feedback**: Large, easy-to-read countdown display with visual alerts as time runs out
- **Black & White Battery Mode**: An optional grayscale display maximises contrast and minimises power draw on the AMOLED panel
- **Smart Battery Management**: A discreet battery indicator with a real-consumption runtime estimate, low-battery alerts at 30/20/10%, automatic power-saving and an optional pure-black AMOLED mode keep the watch alive through long games
- **No Internet Required**: Works completely offline
- **Optimized for Wrist Display**: Designed specifically for the small screen of a smartwatch

---

## How It Works

### The Timers

GridironTimer manages the timers referees need to control:

#### 1. **Game Clock** (Main Countdown)

- **Flag Football**: 20 minutes per half
- **Tackle Football**: 12 minutes per quarter
- **Purpose**: Tracks the official game time that runs continuously during play

#### 2. **Play Clock** (Offense's Time Window)

- **Flag Football**: 25 seconds
- **Tackle Football**: 40 seconds
- **Purpose**: The offense must snap the ball before this clock reaches zero, or they lose a down. This timer resets after each play.

#### 3. **Timeout Clock**

- **Duration**: 60 seconds
- **Purpose**: Tracks official team timeouts, which are brief breaks requested by teams during active play

#### 4. **7-Second Countdown** (Flag Football Only)

- **Duration**: 7 seconds
- **Purpose**: Additional precision timing in certain flag football situations

#### 5. **Halftime Clock**

- **Duration**: Configurable (default 10 minutes)
- **Purpose**: Opens automatically when a period that is followed by a break ends — the first half in Flag mode, the second quarter in Tackle mode. The display switches to the halftime countdown and the period indicator reads **HALFTIME**. When it expires the next period is armed and waiting; long-press the game clock to start it.

### Game Modes

#### **Flag Football Mode**

- Game duration: 20 minutes per half
- Play clock: 25 seconds
- Ideal for recreational and youth leagues
- Perfect for games with shorter rounds and faster play

#### **Tackle Football Mode**

- Game duration: 12 minutes per quarter
- Play clock: 40 seconds
- Designed for standard organized football
- Accommodates longer timeouts and more complex play sequences

### Controls & Buttons

The app features an intuitive button layout optimized for on-wrist operation:

#### **Main Menu**

- **Flag**: Launches Flag Football mode with pre-configured timers
- **Tackle**: Launches Tackle Football mode with pre-configured timers
- **Settings**: Access custom timer durations to match your league's specific rules

#### **During Play** (Timer Screen)

- **Start/Pause/Resume**: Long-press the game clock to start, pause, or resume it. A brief tap is deliberately ignored so rain, a sleeve, or a phantom touch cannot disturb the match. The crown/stem button also starts, pauses, and resumes immediately.
- **Period Indicator**: The game clock shows the period in progress — **1ST HALF** / **2ND HALF** in Flag mode, **Q1**–**Q4** in Tackle mode, and **HALFTIME** during the break.
- **Play Clock Controls**: One-tap access to start the 25-second (flag) or 40-second (tackle) play clock
- **Timeout Timer**: Launch the 60-second timeout clock with a single tap
- Swipe back to see **Resume** and **End match**. The clocks keep their current state. Tap **End match** and then **Confirm end** to discard the session before changing modes.

#### Match recovery on Wear OS 3

Selecting **Flag** or **Tackle** opens a match. Pausing all clocks, leaving the app, or dismissing the timer screen preserves the session. Tap the ongoing notification to return. The match ends automatically once the final period's game clock (the 2nd half in Flag, the 4th quarter in Tackle) reaches zero and no other clock is running or paused. After 60 seconds on the main menu without a match the service stops. Editing settings interrupts the wait. Selecting another mode during that minute cancels shutdown.

In **Settings**, adjust the flag game clock, tackle game clock, 2 minute warning, timeout clock, and the **halftime clock**. Tap the display option to switch between **Keep screen on** (default) and **Wrist wake**, and toggle **Black & white** for a grayscale, lower-power display. Tap **Save** to apply; your values are persisted and restored automatically. The first display option uses more battery. For **Wrist wake**, enable tilt-to-wake in the watch settings. Wear OS 3 may still return to the watch face. Use the notification or reopen the app if that happens.

On first launch the app asks for the **notification permission** (Android 13+). Grant it so the ongoing match notification — your quick way back to a running match — is shown. If you deny it, the match still runs and is recoverable from the app, but the notification stays hidden.

Running clocks use elapsed time including sleep. Paused clocks keep their remaining milliseconds. If Android ends the process, reopening the app restores the last saved match. Alerts cannot fire while the process is absent. After a watch reboot recovery uses the wall clock, so check the time if the system clock changed. Clearing app data removes the saved match.

#### **Physical Watch Buttons**

GridironTimer is fully compatible with your Wear OS smartwatch's physical buttons. A **single press** of the crown/stem (upper) button toggles start, stop, and resume of whichever clock is currently acting as the primary one, so you can run the match with busy hands and without looking at the screen:

- **Game clock**: starts it when ready, pauses it while running, resumes it while paused.
- **Break clock**: starts the pending break between periods, or pauses/resumes a running break.
- **Timeout clock**: pauses/resumes while the timeout screen is showing.
- **Play clock** (Play Clock, Play Clock Only, or a Custom preset with a play-clock primary): pauses/resumes it, or starts it at its configured duration when idle.

Double and triple presses keep the play-clock and timeout shortcuts (40 s / 25 s play clock, timeout), and a long press starts the timeout in tackle mode. The system **power/wake button is never intercepted**, so waking the watch works as usual.

- **Swipe Gestures**: Swipe left/right to navigate between different screens

### Smart Battery Management

A full game can outlast a watch battery, so GridironTimer monitors the charge throughout the match and adapts to keep you going:

- **Discreet battery indicator**: The current charge — plus an estimated remaining time while discharging, e.g. `85%  ~2h 10m` — is shown at the top of the timer and main screens. It stays out of the way (small, muted, hidden in ambient mode) and turns red at or below the lowest alert threshold.
- **Low-battery alerts**: The watch vibrates the first time the battery drops to **30%, 20% and 10%**. Alerts route through the same system as the match timers, so they honour your alert volume and can be muted in Settings. Each threshold alerts once per crossing and never while charging.
- **Battery-life estimate**: Instead of a generic guess, the app extrapolates from the watch's **real observed consumption** over the last few minutes of play, so the estimate reflects how the battery is actually being drained.
- **Automatic power-saving**: When the battery falls to 30% or less while discharging, GridironTimer automatically switches to a power-saving render — animations are suppressed and the background turns pure black — to squeeze the most runtime out of the remaining charge. The clocks keep running normally.
- **Pure-black AMOLED mode**: Optionally force a pure-black background at all times. Pure black turns AMOLED pixels fully off, the biggest per-pixel power saving available on the panel.
- **Everything is configurable**: Low-battery alerts, automatic power-saving, animations and the pure-black AMOLED background each have an on/off toggle in **Settings**.

---

## Installation on Wear OS Device

Currently, this app is **not publicly available on Google Play** due to Google's restrictions on certain app categories. Follow this guide to install it directly on your Wear OS smartwatch.

### Prerequisites

- **Wear OS smartwatch** (running Wear OS 3.0 or higher recommended)
- **Android Debug Bridge (adb)** installed on your computer
  - Install via Android SDK Platform Tools
  - Or install via Homebrew on macOS: `brew install android-platform-tools`
- **USB cable** (optional: wireless debugging can also be used)
- **Build tools**: Gradle and Android SDK

### Step 1: Enable Developer Mode on Your Watch

1. Go to **Settings** → **About**
2. Scroll down and tap **Build Number** 7 times
3. Go back to **Settings** → **Developer Options**
4. Enable **USB Debugging** (or **Wireless Debugging** if using wireless connection)

### Step 2: Connect Your Watch to Your Computer

**USB Connection:**

```bash
adb connect <watch-ip-address>  # For wireless debugging
# or use USB cable and:
adb devices  # Will list your connected watch
```

**Wireless Connection:**

1. Note the watch's IP address from Settings → Developer Options → Wireless Debugging
2. In Developer Options, find the **pairing code** and **port number**
3. On your computer:

   ```bash
   adb pair <watch-ip>:<port> <pairing-code>
   adb connect <watch-ip>:<port>
   ```

### Step 3: Build the APK

Clone and build the release APK:

```bash
git clone https://github.com/javiyt/gridirontimer.git
cd gridirontimer
./gradlew assembleRelease
```

The APK will be located at: `app/build/outputs/apk/release/app-release.apk`

Alternatively, if you prefer a debug build:

```bash
./gradlew assembleDebug
```

### Step 4: Install on Your Watch

```bash
adb install app/build/outputs/apk/release/app-release.apk
```

If installation fails, you may need to:

- Clear app data: `adb shell pm clear com.gridirontimer`
- Uninstall first: `adb uninstall com.gridirontimer`
- Ensure your watch has enough storage space

### Step 5: Launch the App

On your watch, open the app menu and tap **GridironTimer**, or use:

```bash
adb shell am start -n com.gridirontimer/.MainActivity
```

### Using Pre-built Release APK

If you prefer to skip the build step, you can download pre-built APKs from:

- GitHub Releases (if available): <https://github.com/javiyt/gridirontimer/releases>

## Watch + Phone Pairing (Match History Sync)

The watch app is fully standalone (`com.google.android.wearable.standalone=true`): every match,
correction and archived game works on the watch alone, with the phone app never installed. The
optional phone companion (`:mobile`) mirrors the match history read-only over the Wear OS Data
Layer, so an official who leaves the phone in the locker room still gets the complete game on the
phone once it is back in range — including games played entirely offline.

### Module layout

| Module    | App              | Role                                                              |
|-----------|------------------|-------------------------------------------------------------------|
| `:app`    | Wear OS watch    | Owns the records, runs the clocks, publishes durable data items.  |
| `:mobile` | Android phone    | Optional read-only mirror; never writes watch records.            |
| `:shared` | (library)        | Versioned match data contract, totals logic and sync reconciliation. |

### Installing compatible builds

Both apps share the application ID `yt.javi.gridirontimer` — the Data Layer pairs them by
package, so this must never change on one side only.

1. Build both APKs: `./gradlew :app:assembleDebug :mobile:assembleDebug`.
2. **Signing:** paired builds must be signed with the same certificate. Debug builds made on the
   same machine share the debug keystore and pair out of the box. For releases (or watch and phone
   built on different machines), sign both with one release keystore — Gradle signing configs in
   both module `build.gradle.kts` files.
3. Install the watch APK on the watch and the phone APK on the phone (they are different device
   types, so the shared application ID is fine).

### Testing a paired watch and phone

1. **Standalone first:** with the phone app not installed, play and archive matches on the watch;
   the watch-side match history tests and the game itself must be unaffected.
2. **Late install:** install the phone companion afterwards; on first connection it imports the
   retained games automatically (durable data items are redelivered) without the watch reopening
   anything.
3. **Offline game:** disable the phone (or leave it out of range) and disable watch network access
   before kickoff. Finish and archive the match, close the timer, reconnect in the locker room —
   the phone receives the complete history once, with original timestamps, corrections, score and
   timeout counts.
4. **Resilience:** simulate a connection lost mid-game and a sync that never returns. Clock
   controls, alerts, event capture, local review and finalization stay instant on the watch; after
   reconnection the phone converges with no duplicates (events merge by stable id and revision, so
   replayed older updates, corrections and voids always resolve to the latest state).
5. **Retry path:** the phone screen shows the last successful sync time and a Retry button that
   re-attaches to the Data Layer; a sync failure never interrupts timing or deletes local history.

### Troubleshooting

| Issue                                        | Solution                                                |
|----------------------------------------------|---------------------------------------------------------|
| `adb: device not found`                      | Ensure USB debugging is enabled and device is connected |
| Installation fails with insufficient storage | Uninstall conflicting apps or factory reset the watch   |
| App crashes on startup                       | Ensure Wear OS 3.0+ is installed                        |
| Cannot find APK file                         | Run `./gradlew clean assembleRelease` and try again     |
| Wireless connection issues                   | Try USB cable connection, or restart both devices       |
| Timers don't respond to taps                 | Try using the physical watch buttons instead            |
| Timer display is too small                   | Your watch may be in low-resolution mode; restart it    |
