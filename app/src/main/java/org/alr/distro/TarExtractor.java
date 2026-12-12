package org.alr.distro;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import org.alr.downloads.Downloader;
import org.alr.util.IOUtils;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream;
import org.apache.commons.io.input.CountingInputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Streaming tar extractor with gzip/xz support, symlink and hardlink handling.
 * Android denies hardlink creation in some app sandboxes, so hardlinks gracefully
 * degrade to independent file copies.
 */
public final class TarExtractor {

    public interface Progress {
        void onProgress(String stage, long done, long total);
    }

    private static final int BUFFER = 64 * 1024;

    public void extract(File archive, File targetDir, Progress progress,
                        Downloader.CancelToken cancelToken) throws IOException {
        if (!targetDir.exists() && !targetDir.mkdirs()) throw new IOException("Cannot create " + targetDir);
        long archiveSize = archive.length();
        CountingInputStream counting = new CountingInputStream(
                new BufferedInputStream(new FileInputStream(archive), BUFFER));
        InputStream decompressed = null;
        try {
            decompressed = openDecompressor(counting);
            TarArchiveInputStream tar = new TarArchiveInputStream(decompressed);
            List<TarArchiveEntry> pendingHardlinks = new ArrayList<>();
            TarArchiveEntry entry;
            long lastReport = 0L;
            while ((entry = tar.getNextTarEntry()) != null) {
                if (cancelToken != null) cancelToken.check();
                String name = entry.getName();
                if (name == null) continue;
                File destination = safeResolve(targetDir, name);
                if (destination == null) continue;

                if (entry.isDirectory()) {
                    ensureDirectory(destination);
                    applyMode(destination, entry.getMode(), true);
                } else if (entry.isSymbolicLink()) {
                    ensureParent(destination);
                    deleteIfExists(destination);
                    try {
                        Os.symlink(entry.getLinkName(), destination.getAbsolutePath());
                    } catch (ErrnoException e) {
                        // If symlinks are unavailable, fall back to a copy of the target when possible.
                        File linked = safeResolve(targetDir, entry.getLinkName());
                        if (linked != null && linked.isFile()) copyFile(linked, destination);
                    }
                } else if (entry.isLink()) {
                    pendingHardlinks.add(entry);
                } else if (entry.isFile()) {
                    ensureParent(destination);
                    deleteIfExists(destination);
                    OutputStream out = new FileOutputStream(destination);
                    try {
                        IOUtils.copy(tar, out);
                    } finally {
                        IOUtils.closeQuietly(out);
                    }
                    applyMode(destination, entry.getMode(), false);
                    if (entry.getModTime() != null) {
                        //noinspection ResultOfMethodCallIgnored
                        destination.setLastModified(entry.getModTime().getTime());
                    }
                } else {
                    // Device nodes, fifos and sockets are not supported in unprivileged Android.
                    ensureParent(destination);
                }

                long now = System.currentTimeMillis();
                if (progress != null && now - lastReport > 300) {
                    progress.onProgress("Extrayendo", counting.getByteCount(), archiveSize);
                    lastReport = now;
                }
            }
            // Hardlinks are created after all regular files exist.
            for (TarArchiveEntry link : pendingHardlinks) {
                if (cancelToken != null) cancelToken.check();
                File destination = safeResolve(targetDir, link.getName());
                File source = safeResolve(targetDir, link.getLinkName());
                if (destination == null || source == null || !source.isFile()) continue;
                ensureParent(destination);
                deleteIfExists(destination);
                try {
                    Os.link(source.getAbsolutePath(), destination.getAbsolutePath());
                } catch (ErrnoException e) {
                    copyFile(source, destination);
                }
                applyMode(destination, link.getMode(), false);
            }
            if (progress != null) progress.onProgress("Extrayendo", archiveSize, archiveSize);
        } finally {
            IOUtils.closeQuietly(decompressed);
            IOUtils.closeQuietly(counting);
        }
    }

    private static InputStream openDecompressor(InputStream raw) throws IOException {
        BufferedInputStream in = raw instanceof BufferedInputStream
                ? (BufferedInputStream) raw : new BufferedInputStream(raw, BUFFER);
        in.mark(8);
        int b1 = in.read();
        int b2 = in.read();
        int b3 = in.read();
        in.reset();
        if (b1 == 0x1f && b2 == 0x8b) {
            return new GzipCompressorInputStream(in, true);
        }
        if (b1 == 0xfd && b2 == 0x37 && b3 == 0x7a) {
            return new XZCompressorInputStream(in, true);
        }
        return in;
    }

    /** Resolves a tar entry name inside root, rejecting path traversal. */
    private static File safeResolve(File root, String name) {
        if (name == null) return null;
        String clean = name.replace('\\', '/');
        while (clean.startsWith("./")) clean = clean.substring(2);
        clean = clean.replaceAll("^/+", "");
        if (clean.isEmpty()) return root;
        String[] parts = clean.split("/");
        for (String part : parts) {
            if (part.equals("..")) return null;
        }
        return new File(root, clean);
    }

    private static void ensureDirectory(File dir) throws IOException {
        if (dir.isDirectory() && !isSymlink(dir)) return;
        if (existsNoFollow(dir)) deleteIfExists(dir);
        if (!dir.mkdirs() && !dir.isDirectory()) throw new IOException("Cannot create " + dir);
    }

    private static boolean isSymlink(File file) {
        try {
            StructStat stat = Os.lstat(file.getAbsolutePath());
            return OsConstants.S_ISLNK(stat.st_mode);
        } catch (ErrnoException e) {
            return false;
        }
    }

    private static boolean existsNoFollow(File file) {
        try {
            Os.lstat(file.getAbsolutePath());
            return true;
        } catch (ErrnoException e) {
            return false;
        }
    }

    private static void ensureParent(File file) throws IOException {
        File parent = file.getParentFile();
        if (parent != null) ensureDirectory(parent);
    }

    private static void deleteIfExists(File file) throws IOException {
        if (!existsNoFollow(file)) return;
        boolean directory = false;
        try {
            StructStat stat = Os.lstat(file.getAbsolutePath());
            directory = OsConstants.S_ISDIR(stat.st_mode);
        } catch (ErrnoException ignored) {
        }
        if (directory) {
            IOUtils.deleteRecursive(file);
        } else if (!file.delete()) {
            throw new IOException("Cannot replace " + file);
        }
    }

    private static void copyFile(File source, File destination) throws IOException {
        InputStream in = new FileInputStream(source);
        OutputStream out = new FileOutputStream(destination);
        try {
            IOUtils.copy(in, out);
        } finally {
            IOUtils.closeQuietly(in);
            IOUtils.closeQuietly(out);
        }
    }

    private static void applyMode(File file, int mode, boolean directory) {
        if (mode <= 0) mode = directory ? 0755 : 0644;
        int permissions = mode & 0777;
        // PRoot runs unprivileged: the single app UID plays the role of root. Several
        // official images (notably Fedora) ship read-only directories such as
        // /etc/pki/ca-trust/extracted/pem (0555) and mode 0444 files. When the tar lists
        // a directory before its children, honouring 0555 literally makes the next
        // open()/mkdir() fail with EACCES and aborts extraction. It would also stop
        // apt/dnf from adding files later. Always keep the owner entry usable.
        permissions |= directory ? 0700 : 0600;
        try {
            Os.chmod(file.getAbsolutePath(), permissions);
        } catch (ErrnoException ignored) {
            // Best effort; Android may deny chmod on some filesystems.
        }
        if ((permissions & OsConstants.S_IXUSR) != 0) {
            //noinspection ResultOfMethodCallIgnored
            file.setExecutable(true, false);
        }
    }
}
