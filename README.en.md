# Backscreen DotMatrix

[![CI](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml/badge.svg)](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Proprietary-red)](LICENSE)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3ddc84)

[简体中文](README.md) | [English](README.en.md)

> A native Android app for the back screen of the STEPX Neo (a 17×23 MiniLED panel, 391 cells). Flip the phone face-down and the back screen shows the current time and battery level; it can also display artwork, photos, text, hand-drawn doodles, animations and notification reminders. A standalone APK that does not depend on the Studio container runtime and introduces no third-party libraries.

Scope in one sentence: it serves **this one back screen on this one device only**. It is not a generic dot-matrix tool, it does not target other device models, and it never bypasses platform authentication.

## Table of Contents

- [1. Introduction](#1-introduction)
- [2. Features](#2-features)
- [3. How It Works](#3-how-it-works)
- [4. Requirements](#4-requirements)
- [5. Building](#5-building)
- [6. Installation & Deployment](#6-installation--deployment)
- [7. Configuration](#7-configuration)
- [8. Usage & Verification](#8-usage--verification)
- [9. Architecture & Repository Layout](#9-architecture--repository-layout)
- [10. Development & Testing](#10-development--testing)
- [11. Known Limitations & Troubleshooting](#11-known-limitations--troubleshooting)
- [12. Documentation Map](#12-documentation-map)
- [13. Community & Contributing](#13-community--contributing)
- [14. License & Third Party](#14-license--third-party)

## 1. Introduction

The project started as a dot-matrix tool running inside a Step Studio container: the page was hosted by the platform runtime and frames were written through the container. It could draw, but three things blocked further progress:

| Problem | Symptom | What the native rewrite does |
|---|---|---|
| Uncontrollable container lifecycle | After backgrounding, the screen froze on the last frame | A foreground service + sensor events + minute broadcasts drive frame pushes |
| Page layout constrained by the platform | Artwork, patterns, text and drawing required jumping between pages | Five self-drawn tabs; editing features merged into one tab with in-page segments |
| Platform SDK dependency | Heavy build chain, no precise control over request volume | Zero-dependency build (aapt2 / javac / d8 / zipalign / apksigner) |

The rewrite keeps the original layout parameters and asset semantics (templates `c1`/`c2`/`c6`/`c7`, brightness levels, night dimming), and moves "when to push, what to push, which screen to push to" entirely into the app.

### 1.1 Terminology

| Term | Meaning |
|---|---|
| Back screen | The 17×23 MiniLED dot-matrix area on the back of the device; the app's only output surface |
| Frame | One push of 391 cells; each cell is a brightness value from 0 to 255 |
| Key / keyhost | A user-owned Studio work package that carries a platform-approved API Key; the app neither creates nor modifies it |
| Channel / MCP | The local HTTP JSON-RPC service (`127.0.0.1:8765/mcp`); the only legitimate way to write the back screen |
| Flip-to-push | The default rhythm: push a frame as soon as the back side faces up |
| Custom frame | A frame written through the channel and persisted by the system; it is dispatched first when the back screen lights up |

## 2. Features

### 2.1 Five tabs

| Tab | What it does | Key points |
|---|---|---|
| Clock | Choose a template, adjust brightness, enable night dimming | Four layouts: time + battery, time only, battery only, time + weather; automatic night dimming |
| Edit | Artwork, patterns, text and drawing in one tab with segments | Built-in artwork grid; photo cropping + threshold + dithering; text rasterization; three brush sizes (1×1 / 2×2 / 3×3) |
| Motion | Procedural animations, built-in grayscale GIFs, gallery GIFs, motion game | Breathing, starfield, sound wave, life, fireworks, second tick, banner; heart, snow, wave, meteor, pinwheel, blocks; background GIF decoding and frame skipping above the rate limit |
| Remind | Push notification source and title to the back screen | Recognizes WeChat, QQ, SMS and other sources; filter by source; global reminder switch |
| Settings | Central place for global preferences | Push rhythm, screen-on catch-up, night dimming, motion sensitivity, auto wake of the back screen |

The floating `↑` button at the bottom right means "send to back screen": tap it any time to push the current picture manually, for debugging or catch-up; day-to-day pushes happen automatically on flip and screen-on events.

"Motion Tetris" is an easter-egg feature: tilt the phone to move left/right, tilt forward to rotate. While playing, the back screen stays on and all pushes are muted; on exit the previous content and rhythm are restored.

### 2.2 Top-bar "More" menu

API channel (API Key), back-screen status, export backup, import backup, clear all data, help, install keyhost component, background keep-alive settings, push rhythm, language (follow system / Chinese / English), copy frame code.

Low-frequency debugging items (copy frame code) and destructive actions (clear data) live in the menu instead of the main UI.

### 2.3 Two push rhythms

| Rhythm | Behavior | Power | When to use |
|---|---|---|---|
| Flip-to-push (default) | Push immediately on flip; refresh on every minute while the back side is up; stop refreshing and turn the screen off when flipped back | Lower: works only on flips and minute boundaries | Daily use |
| Always-on minute | Push a frame every minute in the background, even without flipping | Noticeably higher: needs a wake lock and the system freezer disabled | The back screen must stay live and standby drain is acceptable |

Both the Settings tab and the More menu point to the same setting.

## 3. How It Works

```
        Flip                   Orientation              Write
  ┌─────────────┐   ┌──────────────────────┐   ┌──────────────────┐
  │ Accel. 5 Hz │ → │ z < −5.5 = back up   │ → │ wake → frame → push │
  └─────────────┘   │ same side: once/2 s  │   └──────────────────┘
                     └──────────────────────┘            │
                                                          ↓
                                    back up: push on minute marks; face up: stop
```

The eight steps of a flip push: sample (accelerometer callback) → decide (z-axis threshold) → throttle (one handling per orientation per 2 s) → wake (wake the back screen from a worker thread) → compose (render 391 cells from the current template) → push (write through the MCP channel) → keep refreshing (minute-aligned loop while back side is up) → finish (stop the loop and turn the screen off when flipped back, **keeping** the written frame). Failure branches, component boundaries and per-item responsibilities are defined in [System Composition and Constraints](docs/02-architecture/SYSTEM.md), section 3.

### 3.1 Three external prerequisites

| Prerequisite | Form | Symptom when missing |
|---|---|---|
| System MCP service | Local HTTP JSON-RPC at `127.0.0.1:8765/mcp` | All pushes fail; the UI shows "waiting for channel" |
| Keyhost component | A separate APK that must have been activated by the platform once; provides the approved API Key | The channel returns 401 |
| System back-screen service | `BackScreenDisplayManager` (inside `system_server`) | Cannot wake or take over the back screen |

The key only works while "that work package is installed and activated"; it is independent of this app's process, so a different package name and uid still pass authentication. The app **never creates, modifies or impersonates** keys. Public distribution ships no keyhost component and no API Key; bring your own work package.

### 3.2 Three hard constraints

| Constraint | Consequence of violation |
|---|---|
| Push rate is limited to 120/min (burst 20); 401 and 429 are never retried | Retries amplify throttling, key frames get dropped and the screen freezes on stale content |
| All channel calls must run on a worker thread | Main-thread networking causes UI freezes or ANR |
| The flip path must never clear the custom frame | The back screen falls back to the system idle layer and the app content disappears |

## 4. Requirements

| Item | Requirement |
|---|---|
| Device | STEPX Neo (Step AOS) with the 17×23 MiniLED back screen |
| Android | Minimum API 26, target API 34; validated on Android 16 / API 36 |
| Network | No internet needed; the only traffic is loopback |
| Device prerequisites | Install whitelist, `SYSTEM_ALERT_WINDOW=allow`, `cached_apps_freezer=disabled` |
| Build machine | Windows (primary path) or Linux (legacy script); JDK 17 + Android SDK build-tools 34 + android-34 platform |
| Keyhost | Your own Studio work package (not bundled here) |
| License | Proprietary personal project; no permission to use, modify or distribute (see [License & Third Party](#14-license--third-party)) |

## 5. Building

Artifacts are written to the **repository root** (not `dist/`). The `full` mode injects everything under `app/assets/` into the APK; the `light` mode omits the keyhost component.

```bash
# Windows (primary path)
cmd //c "app\\build.cmd <versionName> <versionCode> full"

# Linux (legacy script; verify equivalence with the Windows path yourself)
./app/build.sh <versionName> <versionCode>
```

Toolchain paths and signing parameters are configured at the top of `app/build.cmd` / `app/build.sh`. They are machine-specific; adjust them per the comments in the scripts when switching machines:

- Requires `aapt2` / `d8` / `zipalign` / `apksigner` (build-tools 34.0.0), `android.jar` (android-34) and JDK 17;
- Signing uses your own keystore; how to supply the passphrase is documented in the script comments. Key material is never committed and the passphrase never enters the public repository;
- The build writes `versionName` / `versionCode` back into `app/AndroidManifest.xml`; do not hand-edit the version fields.

Version pinning and build-step ordering are documented in [Build Environment and Toolchain](docs/06-operations/BUILD-ENV.md).

## 6. Installation & Deployment

Run the following commands from the repository root; replace `<serial>` with the device serial.

```bash
# 1) Install whitelist (adb install is rejected without it)
adb -s <serial> shell "settings put secure usb_install_item_com.amoo.backscreen '<name>:1'"

# 2) Install (this resets appops, so it must happen before granting)
adb -s <serial> install -r dotmatrix-native-<versionName>-full.apk

# 3) Grants and the global switch (the order must not be reversed)
adb -s <serial> shell appops set com.amoo.backscreen SYSTEM_ALERT_WINDOW allow
adb -s <serial> shell settings put global cached_apps_freezer disabled

# 4) Launch
adb -s <serial> shell am force-stop com.amoo.backscreen
adb -s <serial> shell am start -n com.amoo.backscreen/.MainActivity
```

The wrapper script that performs all of the above in order is `deploy.cmd <apk path> [adb path]` (whitelist → keyhost → channel self-check → main app → re-grant → disable global freezer → launch).

### 6.1 Three deployment facts you must know

1. **Reinstalling resets appops**: after `adb install -r`, grants must be re-applied, otherwise pushes fail silently with no visible error in the UI.
2. **The global freezer switch is a device-wide cost**: `cached_apps_freezer=disabled` stops the system from freezing any background app and increases standby drain; roll back with `enabled`, at the price of losing flip detection while the screen is off.
3. **The order is fixed: install → grant → switch → launch**: `deploy.cmd` hard-codes this order; manual deployments must follow the commands in section 6 in the same order and read the state back.

Per-command effects, risks and rollback are documented in the command table of the [Operations Manual](docs/06-operations/README.md).

## 7. Configuration

| Setting | Where | Notes |
|---|---|---|
| Push rhythm | Settings tab / More menu | Flip-to-push (default) or always-on minute |
| API channel key | More menu → API channel | Enter the key issued for your own Studio work package; this repository ships no default key |
| Night dimming | Settings tab | Lowers back-screen brightness during the configured period |
| Screen-on catch-up | Settings tab | Push the latest content when the back screen lights up |
| Motion sensitivity | Settings tab | Adjusts parameters around the flip-detection threshold |
| Auto wake of back screen | Settings tab | Whether to wake the back screen before pushing |
| Language | More menu | Follow system / Chinese / English |
| Notification reminders | Remind tab | Filter by source; can be disabled globally |

Defaults and read/write logic are defined in `app/src/com/amoo/backscreen/Prefs.java`.

## 8. Usage & Verification

### 8.1 Daily use

- **Flip to see the time**: face the phone down and the back screen immediately shows the current time and battery; while the back side is up it refreshes on every minute; flipping back stops refreshing and turns the screen off, keeping the last frame.
- **Manual push**: tap the floating `↑` button to push the current picture at any time (logged as manual push).
- **Custom content**: pick artwork/photo/text/drawing in the Edit tab, confirm the preview and push. Custom frames are persisted and dispatched first when the back screen lights up.
- **Reminders**: when a notification arrives, its source and title are pushed to the back screen; the Remind tab can filter by source.

### 8.2 The only hard criterion

Only real push records count. "The service is running", "the heartbeat is running" and "the notification is still there" are all true even when pushes actually fail, and have caused false "fixed" verdicts more than once.

```bash
adb -s <serial> shell "grep 'push len=' /sdcard/Android/data/com.amoo.backscreen/files/push.log | tail -5"
```

Criterion: a line contains `push len=391 ... ok=true` and the `time=HH:mm` on the same line matches the device's current time.

### 8.3 Log keywords

| Keyword | Meaning |
|---|---|
| `face -> BACK_UP (z=…, lag=…ms)` | Flip detected; `lag` is the sensor delivery delay |
| `back up: done in …ms, sensor lag=…, cache=HH:mm` | Frame composed, and which minute the frame used |
| `push len=391 ... ok=true` | A real write to the back screen succeeded |
| `push coalesced` | Duplicate pushes within 5 s were merged (normal, not a failure) |
| `push no-retry` | Gave up on 401 or 429 by design |
| `minute tick on` | Minute broadcast registered and firing |
| `backup tick on` | The minute-refresh loop for the back side is active |

## 9. Architecture & Repository Layout

### 9.1 Layers

```
┌────────────────────────────────────────────────┐
│ UI        MainActivity / DotView / SliderView  │
│           ToggleView / Theme / Str             │
├────────────────────────────────────────────────┤
│ Content   Engine / Font / Img / Draw / Presets │
│           Library / Remind / Anim / GifFrames  │
│           TetrisGame                           │
├────────────────────────────────────────────────┤
│ Business  FrameService (foreground, scheduler) │
│           BackScreen (back-screen wrapper)     │
├────────────────────────────────────────────────┤
│ Channel   McpClient (JSON-RPC over HTTP)       │
├────────────────────────────────────────────────┤
│ Auth      KeyHost / ApkProvider / InstallStatus│
├────────────────────────────────────────────────┤
│ Infra     Prefs / Clock / LogSink / Crash      │
│           BootReceiver / MinuteReceiver        │
│           NotificationWatcher                  │
└────────────────────────────────────────────────┘
```

Component responsibilities, the full call chain and architectural limits are documented in [System Composition and Constraints](docs/02-architecture/SYSTEM.md).

### 9.2 Repository layout

```
.
├── app/
│   ├── AndroidManifest.xml        version and permissions (single write point for versionName)
│   ├── build.cmd                  build: aapt2 → javac → d8 → align → sign
│   ├── build.sh                   legacy Linux build script
│   ├── assets/anims/              built-in grayscale animation GIFs
│   ├── res/                       icons and network security config
│   └── src/com/amoo/backscreen/   all Java sources, single module
├── tests/                         PC test harness (pure Java, device-free)
│   ├── run-tests.cmd              compile and run all three suites
│   └── src/com/amoo/backscreen/   tests and the mock MCP server
├── tools/
│   ├── testdeps/org.json.jar      test dependency (the only third-party jar)
│   ├── docs-check.ps1             docs structure gate (links, levels, meta, registry)
│   └── gen-hashes.ps1             regenerate SHA256SUMS.txt
├── docs/                          layered documentation, entry at docs/INDEX.md
├── deploy.cmd                     one-shot deploy: whitelist → keyhost → check → app → grant → freezer → launch
└── dotmatrix-native-*-full.apk    build artifacts (local only, not committed)
```

Build intermediates (`app/out`, `app/build`), signing files, APKs and `dist/` are excluded by `.gitignore` and never enter version control.

## 10. Development & Testing

### 10.1 Where to change what

| Goal | Main files | Notes |
|---|---|---|
| UI, tabs, card layout | `MainActivity`, `Theme`, `DotView`, `ToggleView` | Strings go through `Str.t()`; new keys must be registered in the dictionary or the English UI falls back to Chinese |
| Push timing, sensors, refresh loops | `FrameService` | Every new push path must count against the rate budget and check the game-mode guard |
| Channel protocol and requests | `McpClient` | The client version must match the manifest; protocol changes require on-device verification |
| Back-screen logic, diagnostics export | `BackScreen` | Never retry 401/429; export names must avoid legacy collisions |
| Render templates, glyphs, artwork | `Engine`, `Font`, `Presets`, `Img` | Canvas is fixed at 391 cells; do not change the resolution |
| Settings and defaults | `Prefs` | New fields must be added in all three places: read, write, default |
| Bilingual strings | `Str` | Register Chinese and English in pairs |

### 10.2 Tests and gates

```bash
# PC test harness: rendering, protocol parsing, input and rule logic (JDK 17)
cmd //c "tests\\run-tests.cmd"

# Docs structure gate: links, heading levels, meta fields, registry
powershell -File tools/docs-check.ps1
```

- The test harness exits non-zero on failure and can serve directly as a CI gate;
- Device-side read-only checks (push mode, freezer switch, wake locks, channel connectivity) require the actual device and are run by the matching operations scripts;
- Gates verify structure only, not whether a sentence is true. **All gates green does not mean the docs are correct**; this boundary is codified as R-021 in the [Engineering Rules](docs/RULES.md).

### 10.3 Minimal change loop

1. Change the source → build → install → re-grant → flip and verify a real push in `push.log` (`ok=true`).
2. Run the PC test harness and the docs gate.
3. Stage explicit paths and check `git diff --cached --name-only` before committing.
4. Never inline backticks or `$()` in commit messages (the shell performs command substitution).

The pre-commit checklist and prohibitions are in the "Commit and Verify" section of the [Engineering Rules](docs/RULES.md); the only accepted definition of "fixed" is a real push record.

## 11. Known Limitations & Troubleshooting

### 11.1 Known limitations

These are not bugs to fix; they follow from this device and its system capabilities. Mechanisms and cost analysis are in section 7 of [System Composition and Constraints](docs/02-architecture/SYSTEM.md); read the [Decision Records](docs/03-decisions/DECISIONS.md) before changing anything.

| Limitation | Impact | Current mitigation |
|---|---|---|
| All accelerometers on this device are `Non-wakeup` | In deep sleep, events stay in the hardware FIFO and flip latency goes from milliseconds to seconds | Hold a partial wake lock in event mode; register the proximity sensor as a wake-up patch |
| System freezing outranks wake locks | With no event flags the process is suspended and the wake lock is marked DISABLED | Disable the global freezer switch (device-wide cost) |
| No API to read the frame back | The back screen is a separate hardware LED and the system reports a single Display, so **screenshots cannot verify it** | Verify by physically flipping; logs prove "written", not "how it looks" |
| The stock back-screen control runs inside `system_server` | It can refresh in deep sleep because it calls the vendor HAL directly; third-party apps cannot copy that path | Accept flip latency of hundreds of milliseconds; no equivalence claims |
| Rate limiting is controlled by the platform | The app can only send fewer requests, not raise the quota | Throttle + coalesce + never retry |

Measured flip-delivery latency and open items are recorded in the [Changelog](docs/04-progress/CHANGELOG.md); do not quote them as constants.

### 11.2 Troubleshooting quick table

| Symptom | Check first | Details |
|---|---|---|
| No reaction at all when flipped | Is the process alive, is it frozen, was the global freezer switch reset | [Troubleshooting §1](docs/05-troubleshooting/README.md) |
| Time stops at the flip moment | Did the minute-refresh loop for the back side start | [Troubleshooting §2](docs/05-troubleshooting/README.md) |
| UI says "waiting for channel" but the channel works | Does the handshake return 200, is the keyhost installed and activated | [Troubleshooting §3](docs/05-troubleshooting/README.md) |
| Everything looks fine after an upgrade but pushes fail | Was appops reset by the reinstall | Command table in the [Operations Manual](docs/06-operations/README.md) |
| 429 responses appear | Is any concurrent push path bypassing the throttle | Section 6 of [System Composition and Constraints](docs/02-architecture/SYSTEM.md) |

Every troubleshooting entry includes a "failed approaches" record of what has been tried and proven ineffective, so you do not repeat them.

## 12. Documentation Map

Three layers, ordered by how often you need them. The document tree and supersession relationships are in the [Docs Index](docs/INDEX.md).

### 12.1 Frequently used (must update together with changes)

| Document | Answers |
|---|---|
| [Project Overview](docs/01-overview/README.md) | What it is, where the boundaries are, terminology |
| [System Composition and Constraints](docs/02-architecture/SYSTEM.md) | What it is made of, the full call chain, hard constraints, known limits |
| [Engineering Rules](docs/RULES.md) | Non-negotiable disciplines, numbered, with consequences |
| [Troubleshooting Manual](docs/05-troubleshooting/README.md) | Symptom → root cause → diagnosis → fix → failed approaches |
| [Operations Manual](docs/06-operations/README.md) | How to run commands, where the risks are, what not to do |

### 12.2 As needed (read when the task touches them)

| Location | Content |
|---|---|
| [Decision Records](docs/03-decisions/DECISIONS.md) | Why it is this way, what it costs, what has been superseded |
| [Changelog](docs/04-progress/CHANGELOG.md) | What each batch did, evidence, open items |
| [Handoff](docs/04-progress/HANDOFF-2026-11-06.md) | Current state, first recovery step |
| [Task Board](docs/07-tasks/ROADMAP-2026-11-06.md) | What remains, acceptance criteria |
| [Backlog](docs/07-tasks/BACKLOG.md) | Derived view; the task board wins on conflicts |
| [Memory Index](docs/08-memory/INDEX.md) | High-frequency context and data retrieval commands |
| [Build Environment](docs/06-operations/BUILD-ENV.md) | Toolchain versions and build-step ordering |

## 13. Community & Contributing

- File bugs and suggestions via [GitHub Issues](https://github.com/Lanigelevent/backscreen-dotmatrix/issues); read the [Contributing Guide](CONTRIBUTING.md) first;
- Participation implies agreement with the [Code of Conduct](CODE_OF_CONDUCT.md);
- Report security issues privately per the [Security Policy](SECURITY.md); do not disclose details in public issues.

This is a single-maintainer personal project: issues and reproducible bug reports are welcome; external PRs will be reviewed but are not guaranteed to be merged (the license is proprietary, see the next section).

## 14. License & Third Party

### 14.1 License

All original code is **proprietary**, all rights reserved: this repository is public for viewing and reference only, with no permission to use, modify or distribute. Full text in [LICENSE](LICENSE).

### 14.2 Third party

- The only third-party component ever bundled in release APKs is the keyhost package (from the user's own Studio work); it is not distributed publicly;
- The project itself pulls in no third-party libraries or AndroidX; `tools/testdeps/org.json.jar` is used only by the PC test harness and never enters the APK;
- The keystore required for signing exists only on the build machine; it is never committed and its passphrase never enters the public repository.

### 14.3 Versioning and artifacts

The version is defined by `versionName` / `versionCode` in `app/AndroidManifest.xml`; version history, artifact hashes and open items are recorded in the [Changelog](docs/04-progress/CHANGELOG.md). Do not copy numbers by hand.
