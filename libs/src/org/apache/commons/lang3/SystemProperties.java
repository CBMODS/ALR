package org.apache.commons.lang3;

/**
 * Minimal compatibility shim for the subset of commons-lang3 that
 * commons-compress references (see TarArchiveEntry#normalizeFileName).
 *
 * Shipping the real commons-lang3 jar would add ~700 KB to the APK plus a large
 * dex, and only two members are actually reachable from the code paths used by
 * ALR. This class keeps the exact public signature so the constant-pool
 * reference resolves, and returns the same value the real implementation would
 * produce on Android (System.getProperty("os.name") == "Linux").
 */
public final class SystemProperties {

    private SystemProperties() {
    }

    public static String getOsName() {
        return System.getProperty("os.name", "");
    }

    public static String getOsNameNoGc() {
        return getOsName();
    }

    public static String getJavaHome() {
        return System.getProperty("java.home", "");
    }

    public static String getJavaVendor() {
        return System.getProperty("java.vendor", "");
    }

    public static String getJavaVersion() {
        return System.getProperty("java.version", "");
    }

    public static String getUserDir() {
        return System.getProperty("user.dir", "");
    }

    public static String getUserHome() {
        return System.getProperty("user.home", "");
    }

    public static String getUserName() {
        return System.getProperty("user.name", "");
    }

    public static String getFileSeparator() {
        return System.getProperty("file.separator", "/");
    }

    public static String getLineSeparator() {
        return System.getProperty("line.separator", "\n");
    }

    public static String getPathSeparator() {
        return System.getProperty("path.separator", ":");
    }
}
