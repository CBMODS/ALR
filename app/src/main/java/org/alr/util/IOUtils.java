package org.alr.util;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Small IO helpers used across ALR. */
public final class IOUtils {

    private IOUtils() {}

    public static void closeQuietly(Closeable c) {
        if (c == null) return;
        try { c.close(); } catch (IOException ignored) {}
    }

    public static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        out.flush();
    }

    public static long copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            if (limit > 0 && total + read > limit) {
                throw new IOException("Entry exceeds size limit");
            }
            out.write(buffer, 0, read);
            total += read;
        }
        out.flush();
        return total;
    }

    public static String readText(File file) throws IOException {
        InputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out);
            return out.toString("UTF-8");
        } finally {
            closeQuietly(in);
        }
    }

    public static void writeText(File file, String text) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Cannot create " + parent);
        }
        deleteSymlinkIfAny(file);
        OutputStream out = new FileOutputStream(file);
        try {
            out.write(text.getBytes("UTF-8"));
        } finally {
            closeQuietly(out);
        }
    }

    public static void writeBytes(File file, byte[] data) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Cannot create " + parent);
        }
        deleteSymlinkIfAny(file);
        OutputStream out = new FileOutputStream(file);
        try {
            out.write(data);
        } finally {
            closeQuietly(out);
        }
    }

    /**
     * A rootfs may expose configuration files as absolute symlinks (for example
     * systemd's /etc/resolv.conf -> /run/systemd/resolve/stub-resolv.conf). Writing
     * through such a link from the app process would either fail or touch a host path,
     * so replace the link with a regular file instead.
     */
    private static void deleteSymlinkIfAny(File file) throws IOException {
        try {
            StructStat stat = Os.lstat(file.getAbsolutePath());
            if (OsConstants.S_ISLNK(stat.st_mode) && !file.delete()) {
                throw new IOException("Cannot replace symlink " + file);
            }
        } catch (ErrnoException ignored) {
            // The file does not exist yet; nothing to replace.
        }
    }

    /**
     * Deletes a tree without ever following symbolic links. Rootfs images contain
     * absolute symlinks that would otherwise resolve to unrelated host paths.
     */
    public static void deleteRecursive(File file) {
        if (file == null) return;
        StructStat stat = lstat(file);
        if (stat == null) return;
        if (OsConstants.S_ISDIR(stat.st_mode)) {
            // Rootfs images may contain read-only directories (0555) left behind by an
            // interrupted install. Restore owner access before descending so the tree can
            // always be removed instead of surviving and breaking the next attempt.
            try {
                Os.chmod(file.getAbsolutePath(), (stat.st_mode & 07777) | 0700);
            } catch (ErrnoException ignored) {
            }
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursive(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    public static long sizeRecursive(File file) {
        if (file == null) return 0;
        StructStat stat = lstat(file);
        if (stat == null) return 0;
        if (OsConstants.S_ISREG(stat.st_mode)) return stat.st_size;
        if (!OsConstants.S_ISDIR(stat.st_mode)) return 0;
        long total = 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) total += sizeRecursive(child);
        }
        return total;
    }

    private static StructStat lstat(File file) {
        try {
            return Os.lstat(file.getAbsolutePath());
        } catch (ErrnoException e) {
            return null;
        }
    }

    public static String sha256(File file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 unavailable", e);
        }
        InputStream in = new FileInputStream(file);
        try {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) digest.update(buffer, 0, read);
        } finally {
            closeQuietly(in);
        }
        return Hex.encode(digest.digest());
    }

    public static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double value = bytes;
        String[] units = {"KB", "MB", "GB", "TB"};
        for (String unit : units) {
            value /= 1024.0;
            if (value < 1024.0) return String.format(java.util.Locale.US, "%.1f %s", value, unit);
        }
        return String.format(java.util.Locale.US, "%.1f PB", value / 1024.0);
    }
}
