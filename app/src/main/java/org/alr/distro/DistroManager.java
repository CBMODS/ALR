package org.alr.distro;

import android.content.Context;

import org.alr.R;
import org.alr.downloads.DockerRegistry;
import org.alr.downloads.Downloader;
import org.alr.storage.Storage;
import org.alr.util.IOUtils;
import org.alr.util.LocaleHelper;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Downloads, verifies, extracts and removes distributions. */
public final class DistroManager {

    public interface InstallCallback {
        void onProgress(String distroId, String stage, int percent, long done, long total);
        void onComplete(String distroId, Distro distro);
        void onError(String distroId, String message, Throwable error);
    }

    private final Context context;
    private final Storage storage;
    private final Downloader downloader;
    private final DockerRegistry dockerRegistry;
    private final RootfsConfigurator configurator;
    private final TarExtractor extractor = new TarExtractor();
    private final Set<String> installing = Collections.synchronizedSet(new HashSet<String>());
    private final java.util.Map<String, Downloader.CancelToken> cancelTokens =
            Collections.synchronizedMap(new java.util.HashMap<String, Downloader.CancelToken>());

    public DistroManager(Context context, Storage storage) {
        this.context = context.getApplicationContext();
        this.storage = storage;
        this.downloader = new Downloader();
        this.dockerRegistry = new DockerRegistry(downloader);
        this.configurator = new RootfsConfigurator(context);
    }

    public List<Distro> getInstalledDistros() {
        List<Distro> result = new ArrayList<>();
        for (Distro distro : DistroRegistry.all()) {
            if (storage.isInstalled(distro.id)) result.add(distro);
        }
        return result;
    }

    public boolean isInstalled(String id) {
        return DistroRegistry.get(id) != null && storage.isInstalled(id);
    }

    public boolean isInstalling(String id) {
        return installing.contains(id);
    }

    public void cancelInstall(String id) {
        Downloader.CancelToken token = cancelTokens.get(id);
        if (token != null) token.cancel();
    }

    public void remove(String id) {
        storage.deleteDistro(id);
    }

    public void install(final Distro distro, final boolean force, final InstallCallback callback) {
        if (distro == null) {
            callback.onError(null, str(R.string.unknown_distro, ""), null);
            return;
        }
        if (!installing.add(distro.id)) {
            callback.onError(distro.id, str(R.string.install_already_running), null);
            return;
        }
        if (storage.isInstalled(distro.id) && !force) {
            installing.remove(distro.id);
            callback.onComplete(distro.id, distro);
            return;
        }
        final Downloader.CancelToken token = new Downloader.CancelToken();
        cancelTokens.put(distro.id, token);
        new Thread("ALR-Install-" + distro.id) {
            @Override
            public void run() {
                try {
                    doInstall(distro, token, callback);
                    callback.onComplete(distro.id, distro);
                } catch (Exception e) {
                    callback.onError(distro.id, e.getMessage() == null ? e.toString() : e.getMessage(), e);
                } finally {
                    installing.remove(distro.id);
                    cancelTokens.remove(distro.id);
                }
            }
        }.start();
    }

    private void doInstall(Distro distro, Downloader.CancelToken token,
                           InstallCallback callback) throws IOException {
        File archive;
        String verifiedSha;
        String source;

        if (distro.isDocker()) {
            callback.onProgress(distro.id, str(R.string.download_resolving), 1, 0, -1);
            DockerRegistry.Resolved resolved = dockerRegistry.resolve(
                    distro.registryRepo, distro.registryTag, distro.registryArch);
            source = distro.registryRepo + ":" + distro.registryTag + "@" + resolved.imageDigest;
            archive = storage.getDownloadFile(distro.id, ".tar.gz");
            String expected = resolved.layerDigest.substring("sha256:".length());
            if (archive.isFile() && expected.equalsIgnoreCase(IOUtils.sha256(archive))) {
                verifiedSha = expected;
                callback.onProgress(distro.id, str(R.string.download_already), 70, archive.length(), archive.length());
            } else {
                final long layerSize = resolved.layerSize;
                verifiedSha = dockerRegistry.download(resolved, archive, new Downloader.Progress() {
                            @Override
                            public void onProgress(long downloaded, long total) {
                                long effectiveTotal = total > 0 ? total : layerSize;
                                callback.onProgress(distro.id, str(R.string.download_rootfs, distro.displayName),
                                        percent(downloaded, effectiveTotal, 70), downloaded, effectiveTotal);
                            }
                        }, token).sha256;
            }
        } else {
            source = distro.url;
            archive = storage.getDownloadFile(distro.id, ".tar.gz");
            // sha256 may be null for rolling sources that publish no checksum: in that
            // case there is nothing to verify, so the cached archive cannot be trusted
            // and is always downloaded again.
            if (archive.isFile() && distro.sha256 != null
                    && distro.sha256.equalsIgnoreCase(IOUtils.sha256(archive))) {
                verifiedSha = distro.sha256;
                callback.onProgress(distro.id, str(R.string.download_cached), 70, archive.length(), archive.length());
            } else {
                verifiedSha = downloader.download(distro.url, archive, distro.sha256,
                        null, new Downloader.Progress() {
                            @Override
                            public void onProgress(long downloaded, long total) {
                                long effectiveTotal = total > 0 ? total : distro.sizeHint;
                                callback.onProgress(distro.id, str(R.string.download_rootfs, distro.displayName),
                                        percent(downloaded, effectiveTotal, 70), downloaded, effectiveTotal);
                            }
                        }, token).sha256;
            }
        }

        token.check();
        File temp = storage.getInstallTempDir(distro.id);
        IOUtils.deleteRecursive(temp);
        if (!temp.mkdirs()) throw new IOException("Cannot create the temporary directory");
        callback.onProgress(distro.id, str(R.string.extract_fs), 70, 0, archive.length());
        extractor.extract(archive, temp, new TarExtractor.Progress() {
            @Override
            public void onProgress(String stage, long done, long total) {
                callback.onProgress(distro.id, str(R.string.extracting), 70 + (int) percent(done, total, 25), done, total);
            }
        }, token);

        token.check();
        callback.onProgress(distro.id, str(R.string.configure_env), 97, 0, -1);
        configurator.configure(temp, distro);

        IOUtils.writeText(new File(temp, ".alr-installed"), distro.version + "\n");
        JSONObject meta = new JSONObject();
        try {
            meta.put("id", distro.id);
            meta.put("name", distro.displayName);
            meta.put("version", distro.version);
            meta.put("arch", "arm64");
            meta.put("sha256", verifiedSha);
            meta.put("source", source);
            meta.put("installedAt", System.currentTimeMillis());
            meta.put("packageManager", distro.packageManager);
            IOUtils.writeText(new File(temp, ".alr-meta.json"), meta.toString(2));
        } catch (org.json.JSONException e) {
            throw new IOException("Could not write metadata", e);
        }

        File finalDir = storage.getDistroDir(distro.id);
        IOUtils.deleteRecursive(finalDir);
        if (!temp.renameTo(finalDir)) {
            // Some Android filesystems refuse rename of a populated directory; copy then delete.
            copyDirectory(temp, finalDir);
            IOUtils.deleteRecursive(temp);
        }
        callback.onProgress(distro.id, str(R.string.install_completed), 100, archive.length(), archive.length());
    }

    private String str(int resId, Object... args) {
        Context localized = LocaleHelper.wrap(context);
        return args.length == 0 ? localized.getString(resId) : localized.getString(resId, args);
    }

    private static int percent(long done, long total, int scale) {
        if (total <= 0) return 0;
        long p = done * scale / total;
        if (p < 0) p = 0;
        if (p > scale) p = scale;
        return (int) p;
    }

    private static void copyDirectory(File source, File destination) throws IOException {
        try {
            android.system.StructStat stat = android.system.Os.lstat(source.getAbsolutePath());
            if (android.system.OsConstants.S_ISLNK(stat.st_mode)) {
                String target = android.system.Os.readlink(source.getAbsolutePath());
                if (destination.exists() || isSymlink(destination)) destination.delete();
                android.system.Os.symlink(target, destination.getAbsolutePath());
                return;
            }
        } catch (android.system.ErrnoException ignored) {
        }
        if (source.isDirectory()) {
            if (!destination.exists() && !destination.mkdirs()) throw new IOException("Cannot create " + destination);
            File[] children = source.listFiles();
            if (children != null) {
                for (File child : children) copyDirectory(child, new File(destination, child.getName()));
            }
        } else {
            java.io.InputStream in = new java.io.FileInputStream(source);
            java.io.OutputStream out = new java.io.FileOutputStream(destination);
            try {
                IOUtils.copy(in, out);
            } finally {
                IOUtils.closeQuietly(in);
                IOUtils.closeQuietly(out);
            }
            //noinspection ResultOfMethodCallIgnored
            destination.setExecutable(source.canExecute(), false);
            //noinspection ResultOfMethodCallIgnored
            destination.setLastModified(source.lastModified());
        }
    }

    private static boolean isSymlink(File file) {
        try {
            android.system.StructStat stat = android.system.Os.lstat(file.getAbsolutePath());
            return android.system.OsConstants.S_ISLNK(stat.st_mode);
        } catch (android.system.ErrnoException e) {
            return false;
        }
    }
}
