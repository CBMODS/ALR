package org.alr.storage;

import android.content.Context;
import android.content.res.AssetManager;

import org.alr.util.IOUtils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Extracts the bundled ARM64 PRoot runtime from assets into the private app directory.
 * The files are verified to be aarch64 ELF binaries by the build script before packaging.
 */
public final class RuntimeAssets {
    public static final String[] FILES = {
            "proot", "loader", "libtalloc.so.2", "libandroid-shmem.so", "fixexec.so"
    };

    private final Context context;
    private final Storage storage;

    public RuntimeAssets(Context context, Storage storage) {
        this.context = context.getApplicationContext();
        this.storage = storage;
    }

    public File getRuntimeDir() { return storage.getRuntimeDir(); }
    public File getProot() { return new File(storage.getRuntimeDir(), "proot"); }
    public File getLoader() { return new File(storage.getRuntimeDir(), "loader"); }
    public File getFixexec() { return new File(storage.getRuntimeDir(), "fixexec.so"); }

    public synchronized void ensureExtracted() throws IOException {
        File dir = storage.getRuntimeDir();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create runtime dir");
        AssetManager assets = context.getAssets();
        for (String name : FILES) {
            File out = new File(dir, name);
            if (!out.isFile() || out.length() == 0) {
                copyAsset(assets, "native/" + name, out);
            }
        }
        // chmod after every launch in case the app was restored from a backup.
        setExecutable(getProot());
        setExecutable(getLoader());
        setExecutable(new File(dir, "libtalloc.so.2"));
        setExecutable(new File(dir, "libandroid-shmem.so"));
        setExecutable(getFixexec());
    }

    private static void copyAsset(AssetManager assets, String asset, File out) throws IOException {
        InputStream in = assets.open(asset);
        File temp = new File(out.getPath() + ".tmp");
        try {
            OutputStream os = new FileOutputStream(temp);
            try {
                IOUtils.copy(in, os);
            } finally {
                IOUtils.closeQuietly(os);
            }
        } finally {
            IOUtils.closeQuietly(in);
        }
        if (out.exists() && !out.delete()) throw new IOException("Cannot replace " + out);
        if (!temp.renameTo(out)) throw new IOException("Cannot install " + out);
    }

    private static void setExecutable(File file) {
        if (!file.isFile()) return;
        //noinspection ResultOfMethodCallIgnored
        file.setExecutable(true, false);
        //noinspection ResultOfMethodCallIgnored
        file.setReadable(true, false);
    }
}
