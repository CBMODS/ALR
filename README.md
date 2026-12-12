# ALR — Android Linux Runtime

ALR runs real Debian, Ubuntu, Kali, Fedora and Alpine Linux ARM64 userspaces on Android **without root**,
Termux, ADB, BusyBox or any user-installed dependency. It ships an unprivileged
[PRoot](https://proot-me.github.io/) engine, a real PTY terminal, multi-tab
sessions that survive in the background, a UI-independent Java API and an
optional token-protected HTTP API bound to loopback.

The project is built entirely from Termux-native tooling so it can be compiled
on an aarch64 Android device: `aapt2` + `javac` + `d8` + `zipalign` + `apksigner`.

---

## Features

- **Five official distributions (ARM64 only)**
  - Alpine Linux 3.23.8 (musl / `apk`) — official minirootfs tarball.
  - Debian GNU/Linux 13 “trixie” (glibc / `apt`) — official Docker Hub arm64 image layer.
  - Ubuntu 24.04 LTS “noble” (glibc / `apt`) — official Docker Hub arm64 image layer.
  - Kali Linux rolling (glibc / `apt`) — official arm64 image layer, RE-oriented.
  - Fedora Linux 43 (glibc / `dnf`) — official Docker Hub arm64 image layer.
  - The glibc distros (Debian/Ubuntu/Kali/Fedora) are compatible with Ghidra, a
    modern JDK and REA workflows. All can be installed at the same time.
- **Real terminal, not a TextView**
  - The Termux `terminal-emulator`/`terminal-view` sources (Apache-2.0) provide
    ANSI/256-color rendering, scrollback, text selection, copy/paste, IME
    handling, resize and signal delivery.
  - Extra key bar: `CTRL`, `ALT`, `ESC`, `TAB`, arrows, `HOME`/`END`, `PGUP`/`PGDN`,
    keyboard toggle.
- **Multi-session**
  - Independent process, PTY and state per session.
  - Tabs: create, close, rename, restart, switch.
  - Foreground service keeps shells alive in the background; sessions are
    persisted and restored after process death (optional).
- **Modern, minimal UI**
  - Session list and distro manager, dark theme by default with a light theme.
  - Settings for font size, session restore, PRoot compatibility mode, wake lock,
    HTTP API and storage cleanup.
- **UI-independent Java API** (`org.alr.core.LinuxRuntime`)
  - `initialize`, `installDistro`, `createSession`, `closeSession`, `execute`,
    `write`, `read`, `getSessions`, `getInstalledDistros`, `stopAll` and events.
- **Optional local HTTP API** (`org.alr.api.HttpApiServer`)
  - Binds to `127.0.0.1` only, requires a per-install Bearer token.
- **Security**
  - Everything lives in app-private storage; no root and no system modification.
  - Downloads are SHA-256 verified; loopback-only HTTP API; strict input rules.

---

## Requirements

- Android 7.0 (API 24) or newer, **aarch64** device.
- To build: Termux with `aapt2`, `d8`, `zipalign`, `apksigner`, `keytool`,
  JDK 17 and the Android platform 34 `android.jar`.

The app targets **SDK 28** on purpose, so the bundled PRoot binary is allowed to
`exec` guest programs from app-private storage on modern Android. It still
installs and runs on Android 10–15.

---

## Building

```bash
# 1. Java dependencies (Commons Compress/IO, XZ)
scripts/fetch_deps.sh

# 2. Native PTY library (requires clang with aarch64-linux-android target)
scripts/build_native.sh

# 3. Build a signed release APK
scripts/build.sh
# -> dist/ALR-release.apk
```

`scripts/build.sh` accepts these environment overrides:

| Variable       | Default                                             |
|----------------|-----------------------------------------------------|
| `ANDROID_JAR`  | `~/android-sdk/android-34/android.jar`              |
| `JAVA_HOME`    | Termux `java-17-openjdk`                            |
| `MIN_SDK`      | `24`                                                |
| `TARGET_SDK`   | `28`                                                |
| `KEYSTORE`     | `keystore/alr-release.jks`                           |
| `KS_PASS`      | `alr-release-2026`                                  |

> The repository contains a demo release keystore. Replace it with your own for
> any distribution.

Verify the bundled native binaries at any time:

```bash
scripts/verify_binaries.sh
```

---

## Installing

```bash
adb install -r dist/ALR-release.apk
```

Or open `dist/ALR-release.apk` on the device. On first launch, install Alpine
and/or Debian from the **Distributions** section, then tap **New session**.

---

## Java API

```java
LinuxRuntime rt = LinuxRuntime.initialize(context);
rt.installDistro("alpine");                 // async, progress via RuntimeListener
Session s = rt.createSession("alpine", "work", null);
rt.execute(s.id, "uname -m");
rt.write(s.id, "echo hello\n");
String transcript = rt.read(s.id);
rt.closeSession(s.id);
rt.stopAll();
```

See [`docs/api.md`](docs/api.md) for the full surface.

### HTTP API (optional)

Enable it in **Settings → API HTTP**. It listens on `127.0.0.1:8787` by default.

```bash
TOKEN=<token shown in settings>
curl -H "Authorization: Bearer $TOKEN" http://127.0.0.1:8787/api/v1/status
```

Endpoints: `/api/v1/status`, `/distros`, `/sessions`, `/sessions/{id}`,
`/sessions/{id}/execute`, `/sessions/{id}/input`, `/sessions/{id}/output`.

---

## Project layout

```
app/src/main/
  AndroidManifest.xml
  assets/native/            PRoot, loader, talloc, android-shmem
  assets/licenses/          third-party licenses
  java/com/termux/...       vendored terminal emulator/view (Apache-2.0)
  java/org/alr/
    core/                   LinuxRuntime, RuntimeListener
    distro/                 registry, manager, tar extractor, configurator
    downloads/              HTTP downloader, Docker Registry v2 client
    session/                Session, SessionManager, SessionService
    storage/                private-storage helpers, runtime asset extraction
    api/                    loopback HTTP API
    ui/                     MainActivity, TerminalActivity, SettingsActivity
  res/                      layouts, themes, colors, icons
libs/                       Commons Compress/IO, XZ jars
native/                     termux.c (PTY JNI)
scripts/                    fetch_deps, build_native, build, verify_binaries
docs/                       architecture, api, installation, tests, limitations
```

---

## Documentation

- [`docs/architecture.md`](docs/architecture.md)
- [`docs/installation.md`](docs/installation.md)
- [`docs/api.md`](docs/api.md)
- [`docs/test_report.md`](docs/test_report.md)
- [`docs/limitations.md`](docs/limitations.md)
- [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)

---

## License

ALR source is provided for lawful interoperability, education and software
preservation. Vendored components keep their original licenses (PRoot GPLv2,
Termux terminal Apache-2.0, Apache Commons Apache-2.0, XZ for Java public
domain). See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
