# ALR (Android Linux Runtime) - Known Limitations & Technical Notes

1. **Unprivileged PRoot Execution & System Limitations**
   - PRoot uses `ptrace` and user-space system call emulation to run Linux distributions without root access. Certain operations that require real kernel privileges (such as mounting filesystems, manipulating network interfaces directly, or running low-level kernel debuggers) will fail or return permission errors inside the container.
   - Loop devices and raw socket creation are restricted by Android's security sandbox.

2. **Android Storage & File Permissions**
   - All rootfs files, binaries, and temporary files are stored exclusively in the application's private internal storage directory (`/data/user/0/org.alr/files/alr`).
   - Hardlinks in rootfs archives gracefully degrade to independent file copies because standard Android application sandboxes deny hardlink creation across certain directories.

3. **Target SDK & Execution Restrictions**
   - ALR targets **SDK 28 (Android 9)** to ensure full compatibility with PRoot guest execution and dynamic linker requirements without triggering newer Android W^X memory execution restrictions (`targetSdkVersion 28`). However, the app runs cleanly on modern Android versions (Android 10 through Android 14/15) with backward compatibility.
   - Debian APT utilizes HTTP package mirrors, so `usesCleartextTraffic="true"` is enabled in the manifest.

4. **Background Execution & Battery Optimization**
   - PRoot processes run inside background terminal sessions anchored by a foreground service (`SessionService`). Aggressive OEM battery management (such as Samsung's or Xiaomi's task killers) may occasionally terminate background helper processes if the app is excluded from battery optimization whitelists. Enabling "Keep CPU awake" in settings requests a partial wake lock.

5. **Local HTTP API Security**
   - The optional local HTTP API binds strictly to `127.0.0.1` and is never exposed to external network interfaces. Every request requires the cryptographic Bearer token generated during app installation.
