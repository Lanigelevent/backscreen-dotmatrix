# Backscreen DotMatrix

[简体中文](README.md) | [English](README.en.md)

[![CI](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml/badge.svg)](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)
![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3ddc84)

## Project Overview

A native Android app for the back screen of the STEPX Neo (a 17×23 MiniLED panel, 391 cells). Flip the phone face-down and the back screen shows the current time and battery level; it can also display artwork, photos, text, hand-drawn doodles, animations and notification reminders. A standalone APK that does not depend on the Studio container runtime and introduces no third-party libraries.

It serves this one back screen on this one device only: it is not a generic dot-matrix tool, it does not target other device models, and it never bypasses platform authentication. The project started as a dot-matrix tool running inside a Step Studio container; the native rewrite removes three blockers (uncontrollable container lifecycle, page layout constrained by the platform, platform SDK dependency) while keeping the original layout parameters and asset semantics (templates `c1`/`c2`/`c6`/`c7`, brightness levels, night dimming), and moves "when to push, what to push, which screen to push to" entirely into the app.

## Table of Contents

- [Project Overview](#project-overview)
- [Use Cases](#use-cases)
- [Core Features](#core-features)
- [Installation & Usage](#installation--usage)
- [Configuration](#configuration)
- [Usage Examples](#usage-examples)
- [Repository Layout](#repository-layout)
- [Testing](#testing)
- [Contributing](#contributing)
- [License](#license)

## Use Cases

- Show time, battery, weather and custom artwork on the back screen of a STEPX Neo.
- Rasterize gallery photos, text, doodles and GIF animations into 391-cell frames.
- Push notification source and title to the back screen (filterable by source).
- Daily use with flip-to-push and minute-boundary refresh while the back side faces up.

Not suitable for:

- Generic dot-matrix tools or other device models.
- Bypassing platform authentication, forging or redistributing API keys.
- Scenarios that expect screenshot verification of back-screen content without the device (the system exposes no frame read-back interface).

## Core Features

### Five tabs

| Tab | What it does | Key points |
|---|---|---|
| Clock | Choose a template, adjust brightness, enable night dimming | Four layouts: time + battery, time only, battery only, time + weather |
| Edit | Artwork, patterns, text and drawing in one tab with segments | Built-in artwork grid; photo cropping + threshold + dithering; text rasterization; three brush sizes |
| Motion | Procedural animations, built-in grayscale GIFs, gallery GIFs, motion game | Breathing, starfield, sound wave, life, fireworks, second tick, banner; background GIF decoding and frame skipping above the rate limit |
| Remind | Push notification source and title to the back screen | Recognizes WeChat, QQ, SMS and other sources; filter by source; global reminder switch |
| Settings | Central place for global preferences | Push rhythm, screen-on catch-up, night dimming, motion sensitivity, auto wake of the back screen |

The floating `↑` button at the bottom right means "send to back screen": tap it any time to push the current picture manually. "Motion Tetris" is an easter-egg feature: tilt the phone to move left/right, tilt forward to rotate; while playing, the back screen stays on and all pushes are muted.

### Two push rhythms

| Rhythm | Behavior | Power | When to use |
|---|---|---|---|
| Flip-to-push (default) | Push immediately on flip; refresh on every minute while the back side is up; stop refreshing and turn the screen off when flipped back | Lower | Daily use |
| Always-on minute | Push a frame every minute in the background, even without flipping | Noticeably higher: needs a wake lock and the system freezer disabled | The back screen must stay live and standby drain is acceptable |

### Three hard constraints

| Constraint | Consequence of violation |
|---|---|
| Push rate limit 120 frames/min (burst 20); never retry 401 or 429 | Retries amplify the limit, key frames are dropped, the screen freezes on stale content |
| All channel calls must run on a worker thread | Network on the main thread causes UI freeze or ANR |
| The flip path must not clear the custom frame | The back screen falls back to the system standby layer and all app content disappears |

### Three external prerequisites

| Prerequisite | Form | Symptom when missing |
|---|---|---|
| System MCP service | Local HTTP JSON-RPC at `127.0.0.1:8765/mcp` | All pushes fail; the UI shows "waiting for channel" |
| Keyhost component | A separate APK that must have been activated once by the platform, providing an approved API Key | The channel returns 401 |
| System back-screen service | `BackScreenDisplayManager` running inside `system_server` | The back screen cannot be lit or taken over |

A key works as long as "that work package is installed and activated"; it is independent of this app's process. The app never creates, modifies or forges a key. Public distribution includes no keyhost component or API Key.

### Known Limitations

| Limitation | Impact | Current mitigation |
|---|---|---|
| All accelerometers on this device are `Non-wakeup` | During deep sleep, events stay in the hardware FIFO; flip latency goes from milliseconds to seconds | Hold a partial wake lock in event mode and register the proximity sensor as a wake-up patch |
| System freezing outranks wake locks | Without an event flag the process is suspended and the wake lock is marked DISABLED | Disable the global freezer (device-wide cost) |
| No interface to read back frame content | The back screen is independent LED hardware; the system reports a single Display, so screenshots are impossible | Verify by physically flipping; logs prove "written", not "what it looks like" |
| The built-in back-screen control runs inside `system_server` | It can refresh during deep sleep because it calls the vendor HAL directly; third-party apps cannot replicate this | Accept flip latency of hundreds of milliseconds; no equivalence promise |
| The rate limit is enforced by the platform | The app can only reduce requests, not raise the quota | Throttling + coalescing + no retries |

## Installation & Usage

### Requirements

| Item | Requirement |
|---|---|
| Device | STEPX Neo (Step AOS) with the 17×23 MiniLED back screen |
| Android | Minimum API 26, target API 34; verified on Android 16 / API 36 |
| Network | No internet needed; the only communication is the local loopback |
| Device-side prerequisites | Install whitelist, `SYSTEM_ALERT_WINDOW=allow`, `cached_apps_freezer=disabled` |
| Build host | Windows (primary path) or Linux (legacy script); JDK 17 + Android SDK build-tools 34 + android-34 platform |
| Keyhost | Your own Studio work package (not shipped in this repository) |

### Building

The APK is written to the repository root (not `dist/`). The `full` variant injects the whole `app/assets/` directory; `light` omits the keyhost component.

```bash
# Windows (primary path)
cmd //c "app\\build.cmd <versionName> <versionCode> full"

# Linux (legacy script; verify equivalence with the Windows path yourself)
./app/build.sh <versionName> <versionCode>
```

Toolchain paths and signing parameters are configured at the top of `app/build.cmd` / `app/build.sh`. The build needs `aapt2` / `d8` / `zipalign` / `apksigner` (build-tools 34.0.0), `android.jar` (android-34) and JDK 17; signing uses your own keystore, and key material is never committed. The build writes `versionName` / `versionCode` back into `app/AndroidManifest.xml`; do not edit version fields by hand. See [Build environment](docs/OPERATIONS.md) for the locked toolchain versions and step order.

### Installation and deployment

Run the following from the repository root, replacing `<serial>` with the device serial.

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

`deploy.cmd <apk-path> [adb-path]` wraps the whole sequence: whitelist → keyhost → channel self-check → main app → re-grant → disable global freezer → launch.

Three deployment facts you must know:

1. Overwriting an install resets appops: after `adb install -r` you must grant again, or pushes fail silently while the UI looks normal.
2. The global freezer switch is a device-wide cost: `cached_apps_freezer=disabled` stops the system from freezing any background app and increases standby drain.
3. The order is fixed as "install → grant → switch → launch". `deploy.cmd` encodes it; manual deployment must follow the same command order and read back the results.

## Configuration

| Setting | Location | Notes |
|---|---|---|
| Push rhythm | Settings tab / More menu | Flip-to-push (default) or always-on minute |
| API channel key | More menu → API channel | Enter the key issued by your own Studio work package; no default key in this repo |
| Automatic night dimming | Settings tab | Lower back-screen brightness by time window |
| Screen-on catch-up | Settings tab | Push the latest content when the back screen lights up |
| Motion sensitivity | Settings tab | Tunes parameters around the flip detection threshold |
| Auto wake of back screen | Settings tab | Whether to light the back screen before pushing |
| Language | More menu | Follow system / Chinese / English |
| Notification reminders | Remind tab | Filter by source; can be disabled globally |

Defaults and read/write logic live in `app/src/com/amoo/backscreen/Prefs.java`. The top-bar More menu also offers API channel, back-screen status, export/import backup, clear all data, help, install keyhost component, background keep-alive settings and copy frame code.

## Usage Examples

**Example 1: flip to see the time**

Flip the phone face-down: the back screen immediately shows time and battery, refreshes on every minute while face-up, and stops refreshing and turns off when flipped back. The frame already written is preserved.

**Example 2: manual push and custom content**

Tap the floating `↑` button to push a frame immediately. On the Edit tab, choose artwork/photo/text/doodle, confirm the preview and push. Custom frames are persisted and dispatched first when the back screen lights up.

**Example 3: verify that a push really succeeded (the only hard criterion)**

```bash
adb -s <serial> shell "grep 'push len=' /sdcard/Android/data/com.amoo.backscreen/files/push.log | tail -5"
```

Criterion: a `push len=391 ... ok=true` line whose `time=HH:mm` matches the device clock. Only real push records count; "service is running", "heartbeat is alive" and "notification is present" all remain true when pushes actually fail.

Log keywords: `face -> BACK_UP` (flip detected), `back up: done` (frame composed), `push len=391 ... ok=true` (write succeeded), `push coalesced` (duplicate push within 5 s merged; normal), `push no-retry` (401/429 abandoned by design), `minute tick on` (minute broadcast registered).

## Repository Layout

```text
.
├── app/
│   ├── AndroidManifest.xml        Version and permissions (sole writer of versionName)
│   ├── build.cmd                  Build: aapt2 → javac → d8 → align → sign
│   ├── build.sh                   Linux legacy build script
│   ├── assets/anims/              Built-in grayscale animation GIFs
│   ├── res/                       Icons and network security config
│   └── src/com/amoo/backscreen/   All Java sources, single module
├── tests/                         PC test harness (pure Java, no device needed)
│   ├── run-tests.cmd              Compile and run all three suites
│   └── src/com/amoo/backscreen/   Tests and the mock MCP server
├── tools/
│   ├── testdeps/org.json.jar      Test dependency (the only third-party jar)
│   ├── docs-check.ps1             Documentation structure gate
│   └── gen-hashes.ps1             Regenerates SHA256SUMS.txt
├── docs/                          Layered documentation; entry at docs/INDEX.md
├── deploy.cmd                     Deployment wrapper
└── dotmatrix-native-*-full.apk    Build artifact (generated locally, not committed)
```

Build intermediates (`app/out`, `app/build`), signing files, APKs and `dist/` are excluded by `.gitignore`.

## Testing

```bash
# PC test harness: rendering, protocol parsing, input and rule logic (JDK 17)
cmd //c "tests\\run-tests.cmd"

# Documentation structure gate: links, heading levels, metadata, registry
powershell -File tools/docs-check.ps1
```

| Layer | Description |
|---|---|
| PC test harness | Pure Java, no device needed; a failure exits non-zero and can gate CI |
| Documentation structure gate | Checks structure only (links, levels, metadata, registry), not whether sentences are true |
| Device-side read-only checks | Push mode, freezer switch, wake locks, channel connectivity; requires the physical device |
| CI | GitHub Actions [ci.yml](https://github.com/Lanigelevent/backscreen-dotmatrix/actions/workflows/ci.yml) |

Passing criterion: test commands exit 0; on-device "fixed" can only be concluded from a real push record (`push len=391 ... ok=true`). A green gate does not mean the documentation is true (engineering rule R-021).

## Contributing

- File bugs and suggestions via [GitHub Issues](https://github.com/Lanigelevent/backscreen-dotmatrix/issues); read [CONTRIBUTING.md](docs/CONTRIBUTING.md) first.
- Participation implies agreement with [CODE_OF_CONDUCT.md](docs/CONTRIBUTING.md); report security issues privately per [SECURITY.md](docs/CONTRIBUTING.md).
- This is a single-maintainer personal project: issues and reproducible bug reports are welcome; external PRs are reviewed but not guaranteed to merge (contributions are accepted under Apache-2.0).
- Minimal loop for a change: edit source → build → install → re-grant → flip and push, read `push.log` → run the PC harness and docs gate → stage explicit paths and check `git diff --cached --name-only`.
- Read [Engineering rules](docs/CONTRIBUTING.md) and [System composition and constraints](docs/ARCHITECTURE.md) before starting; when adding a setting, update read, save and default in `Prefs.java` together.

## License

Source code is licensed under the **Apache License 2.0**: use, modify and distribute with copyright and license notices preserved. Copyright 2026 Lanigelevent; full text in [LICENSE](LICENSE).

Third party: the only third-party component shipped with the APK is the keyhost component (from the user's own Studio work package), which is not publicly distributed; the project itself includes no third-party libraries or AndroidX; `tools/testdeps/org.json.jar` is used only by the PC test harness and never enters the APK; the build-signing keystore exists only on the build host and is never committed. Versions are defined by `versionName` / `versionCode` in `app/AndroidManifest.xml`.
