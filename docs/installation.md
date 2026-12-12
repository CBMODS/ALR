# ALR Installation Guide

## System Requirements
- **Device:** Android 7.0 (API 24) or newer.
- **Architecture:** ARM64 (`arm64-v8a`, aarch64) only.
- **Root Access:** Not required.

---

## Installation Methods

### Method 1: Installing the Prebuilt Release APK
1. Download `dist/ALR-release.apk` from the repository build outputs.
2. Transfer the APK to your Android device.
3. Install via file manager or ADB:
   ```bash
   adb install -r dist/ALR-release.apk
   ```

### Method 2: Compiling from Source (Termux-Native)
If you have Termux installed on your ARM64 device:
1. Ensure build tools are available:
   ```bash
   pkg install openjdk-17 clang make binutils zip unzip curl
   ```
2. Fetch Java dependencies:
   ```bash
   ./scripts/fetch_deps.sh
   ```
3. Compile the native PTY library:
   ```bash
   ./scripts/build_native.sh
   ```
4. Verify native binaries:
   ```bash
   ./scripts/verify_binaries.sh
   ```
5. Build the signed release APK:
   ```bash
   ./scripts/build.sh
   ```

---

## First Launch & Distribution Setup
1. Open **ALR** from your app launcher.
2. In the **Distributions** section, tap **Install** next to **Alpine Linux** (approx. 4 MB) or **Debian GNU/Linux** (approx. 55 MB).
3. Once installation completes, tap **Open** or **New session** to start an interactive terminal session.
