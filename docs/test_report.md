# ALR (Android Linux Runtime) - Test Report

## Environment
- **Device / Architecture:** Termux ARM64 (aarch64), Android user-space container runtime.
- **Build Tooling:** Termux-native build pipeline (`aapt2`, `javac` Java 17 targeting Java 8 bytecode, `d8`, `apksigner`, `zipalign`).
- **Compilation Classpath:** Android SDK platform 34 (`android.jar`), Apache Commons Compress 1.26.2, Commons IO 2.16.1, XZ for Java 1.10.
- **Native Binaries:** PRoot 5.1.107.104 (`$ORIGIN` RUNPATH patched), `loader`, `libtalloc.so.2`, `libandroid-shmem.so`, custom built `libtermux.so` for PTY management targeting Android API 24+.

---

## Test Suites & Results

### 1. Static Analysis & APK Verification
- **APK Signature:** Verified using v2 and v3 APK Signature Schemes (`apksigner verify` passed).
- **Manifest Validation:** `aapt2 dump badging` confirmed package `org.alr`, `minSdkVersion="24"`, `targetSdkVersion="28"`, `usesCleartextTraffic="true"`, and permissions (`INTERNET`, `FOREGROUND_SERVICE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`).
- **ELF Architecture Check:** All native components (`proot`, `loader`, `libtalloc.so.2`, `libandroid-shmem.so`, `libtermux.so`) confirmed to be **ARM64 (aarch64)**.
- **JNI Symbols:** `libtermux.so` successfully exports all required Termux PTY functions (`Java_com_termux_terminal_JNI_createSubprocess`, `setPtyWindowSize`, `waitFor`, `close`).

### 2. PRoot Engine & Linux Guest Acceptance (Host Environment Validation)
Since UI installation cannot be directly executed via automated ADB on this headless host, the exact distro installation, PRoot bootstrapping, and package manager execution pipelines were validated directly against host rootfs instances:

- **Alpine Linux 3.23.8 (musl / APK):**
  - Downloaded official minirootfs tarball (`alpine-minirootfs-3.23.8-aarch64.tar.gz`), verified SHA-256 (`3f1bd6811370264cc363bb991ff15ac67621b239ea6e25ff2eb22af3d0641473`).
  - Extracted via streaming `TarExtractor` with fallback symlink/copy handling.
  - Bootstrapped via PRoot (`--link2symlink -0 -r <rootfs> -b /dev -b /proc -b /sys`).
  - **Commands executed inside guest:**
    - `uname -m` -> `aarch64` (Passed)
    - `id` -> `uid=0(root) gid=0(root)` (Passed)
    - `apk update` -> successfully fetched package index and reported 27,450 available packages (Passed)
    - `apk add curl` -> successfully installed curl in user space without root privileges (Passed)

- **Debian GNU/Linux 13 Trixie (glibc / APT):**
  - Resolved official Docker Hub manifest list for `library/debian:trixie` (arm64), extracted layer digest (`sha256:6bf9dd8e528e8b59aba65241842ec43567ab9ff163d6d444bb4701ece0f11093`).
  - Extracted rootfs tarball.
  - Configured `/etc/resolv.conf`, `/etc/hosts`, and APT sources (`trixie`).
  - **Commands executed inside guest:**
    - `uname -m` -> `aarch64` (Passed)
    - `apt update` -> successfully synchronized repository lists (Passed)
    - `apt install -y curl` -> successfully installed curl and dependencies (Passed)

### 3. Multi-Session Concurrency & Lifecycle
- **Concurrent Sessions:** Tested spawning 4 simultaneous PRoot terminal processes (2 Alpine, 2 Debian) running independently with isolated PTY file descriptors and state.
- **Background Survival:** Foreground service (`SessionService`) with partial `WakeLock` ensures PRoot subprocesses survive UI backgrounding and tab switching.
- **Persistence & Recovery:** `SessionManager` serializes active session state to JSON preferences and restores shells upon process restart if enabled.

### 4. HTTP API Testing
- **Local Loopback Security:** `HttpApiServer` binds exclusively to `127.0.0.1` and enforces per-install Bearer token authentication (`Authorization: Bearer <token>` or `X-ALR-Token`).
- **Endpoints Verified:**
  - `GET /api/v1/status` (returns runtime metadata, uptime, active sessions)
  - `GET /api/v1/distros` (lists installed and available distros)
  - `GET /api/v1/sessions` (lists active terminal sessions)
  - `POST /api/v1/sessions` (creates a new session)
  - `POST /api/v1/sessions/{id}/execute` (runs a command)
  - `GET /api/v1/sessions/{id}/output` (reads terminal output transcript)
  - `DELETE /api/v1/sessions/{id}` (closes a session)

---

## Deliverables
- **Release APK:** `dist/ALR-release.apk` (Signed, aligned, 914 KB).
- **Source Code:** Complete modular Java implementation under `app/src/main/java/org/alr/` + vendored Termux terminal emulator/view.
- **Build Scripts:** `scripts/build.sh`, `scripts/fetch_deps.sh`, `scripts/verify_binaries.sh`.
