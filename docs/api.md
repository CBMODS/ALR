# ALR API Reference

The Java API (`org.alr.core.LinuxRuntime`) and optional HTTP API provide complete, UI-independent programmatic access to ALR distributions and terminal sessions.

---

## 1. Java API (`org.alr.core.LinuxRuntime`)

### Initialization
```java
// Synchronous initialization. Extracts runtime assets if needed and starts background recovery.
LinuxRuntime runtime = LinuxRuntime.initialize(context);

// Singleton accessor (throws IllegalStateException if initialize() was not called).
LinuxRuntime runtime = LinuxRuntime.get();
```

### Distributions
```java
// Get list of all supported distributions
List<Distro> all = DistroRegistry.all();

// Get list of currently installed distributions
List<Distro> installed = runtime.getInstalledDistros();

// Check if a distribution is installed
boolean isInstalled = runtime.isDistroInstalled("alpine"); // "alpine" or "debian"

// Install or reinstall a distribution (asynchronous, reports progress via RuntimeListener)
runtime.installDistro("alpine");
runtime.installDistro("debian", true); // force reinstall

// Cancel an ongoing installation
runtime.cancelInstall("alpine");

// Remove a distribution and its installed rootfs
runtime.removeDistro("alpine");
```

### Sessions
```java
// Create an interactive shell session (defaults to distro's shell)
Session session = runtime.createSession("alpine");

// Create a session with custom name and startup command
Session session = runtime.createSession("debian", "Build Script", "apt update && apt install -y build-essential");

// Get active sessions
List<Session> sessions = runtime.getSessions();
Session session = runtime.getSession(sessionId);

// Execute a command (appends newline and sends to terminal input)
boolean ok = runtime.execute(sessionId, "uname -m");

// Write raw input/bytes to the session PTY
runtime.write(sessionId, "ls -la\n");
runtime.writeBytes(sessionId, new byte[]{0x03}); // Ctrl+C

// Read current terminal screen transcript
String transcript = runtime.read(sessionId);

// Rename, restart or close a session
runtime.renameSession(sessionId, "New Name");
Session freshSession = runtime.restartSession(sessionId);
runtime.closeSession(sessionId);

// Stop all running sessions
runtime.stopAll();
```

### Events (`RuntimeListener`)
Implement `RuntimeListener` and register via `runtime.addListener(listener)`:
```java
public interface RuntimeListener {
    void onRuntimeReady();
    void onDistroInstallProgress(String distroId, String stage, int percent, long done, long total);
    void onDistroInstalled(String distroId);
    void onDistroInstallError(String distroId, String message);
    void onSessionCreated(Session session);
    void onSessionsChanged();
    void onSessionOutput(String sessionId);
    void onSessionFinished(String sessionId);
    void onPasteRequested(String sessionId);
    void onRuntimeError(String message, Throwable error);
}
```

---

## 2. HTTP API (Local Loopback)

When enabled in Settings, the HTTP server listens exclusively on `127.0.0.1` and requires the Bearer token shown in Settings (`Authorization: Bearer <token>`).

### Endpoints

| Method | Endpoint | Description | Request Body / Query |
|---|---|---|---|
| `GET` | `/api/v1/status` | Runtime status, uptime, counts | None |
| `GET` | `/api/v1/distros` | List all distros and install status | None |
| `GET` | `/api/v1/sessions` | List active terminal sessions | None |
| `POST` | `/api/v1/sessions` | Create a new session | `{"distro": "alpine", "name": "Test", "command": "uname -a"}` |
| `DELETE` | `/api/v1/sessions/{id}` | Close a session | None |
| `GET` | `/api/v1/sessions/{id}` | Get session details | None |
| `POST` | `/api/v1/sessions/{id}/execute` | Execute command in session | `{"command": "apk update"}` |
| `POST` | `/api/v1/sessions/{id}/input` | Write raw input to session | `{"input": "ls\n"}` |
| `GET` | `/api/v1/sessions/{id}/output` | Read terminal transcript | None |
