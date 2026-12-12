package org.alr.storage;

import android.content.Context;

import org.alr.util.IOUtils;

import java.io.File;

/** Centralised storage locations. All data lives in the app private directory. */
public final class Storage {
    private final Context context;
    private final File base;
    private final File rootfs;
    private final File downloads;
    private final File runtime;
    private final File logs;
    private final File tmp;

    public Storage(Context context) {
        this.context = context.getApplicationContext();
        this.base = new File(this.context.getFilesDir(), "alr");
        this.rootfs = new File(base, "rootfs");
        this.downloads = new File(base, "downloads");
        this.runtime = new File(base, "runtime");
        this.logs = new File(base, "logs");
        this.tmp = new File(this.context.getCacheDir(), "proot-tmp");
        ensure(base);
        ensure(rootfs);
        ensure(downloads);
        ensure(runtime);
        ensure(logs);
        ensure(tmp);
    }

    private static void ensure(File dir) {
        if (!dir.exists() && !dir.mkdirs()) {
            // The directory may have been created concurrently.
            if (!dir.exists()) throw new IllegalStateException("Cannot create " + dir);
        }
    }

    public File getBase() { return base; }
    public File getRootfsDir() { return rootfs; }
    public File getDownloadsDir() { return downloads; }
    public File getRuntimeDir() { return runtime; }
    public File getLogsDir() { return logs; }
    public File getTmpDir() { return tmp; }

    public File getDistroDir(String id) { return new File(rootfs, id); }
    public File getInstallTempDir(String id) { return new File(rootfs, "." + id + ".installing"); }
    public File getInstalledMarker(String id) { return new File(getDistroDir(id), ".alr-installed"); }
    public File getDistroMeta(String id) { return new File(getDistroDir(id), ".alr-meta.json"); }
    public File getDownloadFile(String id, String extension) { return new File(downloads, id + extension); }
    public File getPartFile(File destination) { return new File(destination.getPath() + ".part"); }

    public boolean isInstalled(String id) {
        return getInstalledMarker(id).isFile() && getDistroDir(id).isDirectory();
    }

    public long getDistroSize(String id) { return IOUtils.sizeRecursive(getDistroDir(id)); }

    public void deleteDistro(String id) {
        IOUtils.deleteRecursive(getDistroDir(id));
        IOUtils.deleteRecursive(getInstallTempDir(id));
    }

    public void deleteDownloads() {
        IOUtils.deleteRecursive(downloads);
        ensure(downloads);
    }

    public void cleanupTmp() {
        IOUtils.deleteRecursive(tmp);
        ensure(tmp);
    }
}
