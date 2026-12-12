# ALR Architecture & Component Overview

## 1. High-Level Design
ALR (Android Linux Runtime) runs complete Linux user spaces (Alpine and Debian arm64) directly within an unprivileged Android application container using user-space system call virtualization (**PRoot**) and pseudoterminals (**PTY**). 

The application architecture is layered into clean, independent modules:
- **Core Engine (`org.alr.core`)**: Central entry point (`LinuxRuntime`), singleton lifecycle manager, event broadcaster (`RuntimeListener`).
- **Session Subsystem (`org.alr.session`)**: Owns `TerminalSession` instances, manages PTY subprocesses via `SessionManager`, and anchors background survival through a foreground service (`SessionService`).
- **Distribution Manager (`org.alr.distro`)**: Handles download, checksum verification, OCI/Docker registry resolution, tar/gzip/xz extraction, and guest rootfs configuration (`RootfsConfigurator`).
- **Terminal UI (`org.alr.ui`)**: Native Android activities (`MainActivity`, `TerminalActivity`, `SettingsActivity`) built on top of vendored Termux terminal-emulator and terminal-view components.
- **HTTP API Server (`org.alr.api`)**: Optional, secure, loopback-only (`127.0.0.1`) HTTP API server with token authentication.

---

## 2. PRoot & Native Pipeline
- **PRoot Binary:** Shipped as an ARM64 ELF binary compiled with `$ORIGIN` RUNPATH, bundling `loader`, `libtalloc.so.2`, and `libandroid-shmem.so`.
- **PTY Management:** `libtermux.so` is compiled via Termux Clang targeting Android API 24 (`aarch64-linux-android24`), exporting JNI functions to create subprocesses, manage PTY window sizes, and monitor exit statuses.
- **System Call Translation:** PRoot intercepts system calls from the Linux guest and remaps paths, user IDs (`-0` flag makes rootfs processes think they are root), and mounts vital system pseudo-filesystems (`/dev`, `/proc`, `/sys`, `/dev/urandom`).

---

## 3. Storage & Persistence
- **App-Private Data:** All rootfs directories, downloads, runtime binaries, and logs reside under `context.getFilesDir()/alr/`.
- **Extraction:** Tarballs are streamed via Apache Commons Compress through `TarExtractor`, handling gzip and xz compression. Hardlinks gracefully degrade to file copies where Android sandboxes restrict link creation.
- **Session Persistence:** Active session metadata is serialized to JSON in SharedPreferences and optionally restored upon process restart (`SessionManager.restoreIfNeeded()`).
