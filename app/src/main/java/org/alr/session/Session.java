package org.alr.session;

import com.termux.terminal.TerminalSession;

import org.json.JSONException;
import org.json.JSONObject;

/** A single independent Linux terminal session. */
public final class Session {
    public final String id;
    public final String distroId;
    public final String distroName;
    public final long createdAt;
    public volatile String name;
    public volatile String command;
    public volatile TerminalSession terminal;
    public volatile boolean exited;
    public volatile boolean closing;
    public volatile int exitCode = Integer.MIN_VALUE;
    public volatile int pid = -1;

    public Session(String id, String distroId, String distroName, String name,
                   String command, long createdAt) {
        this.id = id;
        this.distroId = distroId;
        this.distroName = distroName;
        this.name = name;
        this.command = command;
        this.createdAt = createdAt;
    }

    public boolean isRunning() {
        return !exited && !closing && terminal != null && terminal.isRunning();
    }

    public String readTranscript() {
        try {
            TerminalSession t = terminal;
            if (t != null && t.getEmulator() != null) {
                return t.getEmulator().getScreen().getTranscriptText();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("id", id);
            json.put("distro", distroId);
            json.put("name", name);
            json.put("command", command == null ? JSONObject.NULL : command);
            json.put("createdAt", createdAt);
            json.put("exited", exited);
        } catch (JSONException ignored) {
        }
        return json;
    }

    public static Session fromJson(JSONObject json) {
        String distro = json.optString("distro", null);
        if (distro == null) return null;
        return new Session(json.optString("id", ""), distro, distro,
                json.optString("name", distro), json.optString("command", null),
                json.optLong("createdAt", System.currentTimeMillis()));
    }
}
