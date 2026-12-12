package org.alr.downloads;

import org.alr.util.IOUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Map;

/**
 * HTTP downloader with resume, redirect handling, progress reporting and SHA-256 verification.
 * All downloads are written to a .part file first so an interrupted install can resume.
 */
public final class Downloader {

    public interface Progress {
        void onProgress(long downloaded, long total);
    }

    public static final class CancelToken {
        private volatile boolean cancelled;
        public void cancel() { cancelled = true; }
        public boolean isCancelled() { return cancelled; }
        public void check() throws IOException {
            if (cancelled) throw new IOException("Cancelado por el usuario");
        }
    }

    public static final class Result {
        public final File file;
        public final String sha256;
        public final long bytes;
        public Result(File file, String sha256, long bytes) {
            this.file = file;
            this.sha256 = sha256;
            this.bytes = bytes;
        }
    }

    private static final int CONNECT_TIMEOUT = 30000;
    private static final int READ_TIMEOUT = 60000;
    private static final String USER_AGENT = "ALR/1.0 (Android Linux Runtime; arm64)";

    public Result download(String url, File destination, String expectedSha256,
                           Map<String, String> headers, Progress progress,
                           CancelToken cancelToken) throws IOException {
        File part = new File(destination.getPath() + ".part");
        File parent = destination.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Cannot create " + parent);
        }

        long existing = part.isFile() ? part.length() : 0L;
        HttpURLConnection connection = open(url, headers, existing);
        int code = connection.getResponseCode();
        if (existing > 0 && code == 416) {
            // The .part file is already complete (or larger than the remote object).
            String actual = IOUtils.sha256(part);
            if (expectedSha256 != null && expectedSha256.length() > 0
                    && expectedSha256.toLowerCase(Locale.US).equals(actual)) {
                connection.disconnect();
                if (destination.exists() && !destination.delete()) {
                    throw new IOException("Cannot replace " + destination);
                }
                if (!part.renameTo(destination)) throw new IOException("Cannot finalize " + destination);
                if (progress != null) progress.onProgress(existing, existing);
                return new Result(destination, actual, existing);
            }
            connection.disconnect();
            if (!part.delete()) throw new IOException("Cannot restart the download");
            existing = 0L;
            connection = open(url, headers, 0);
            code = connection.getResponseCode();
        }
        boolean append = false;
        if (existing > 0 && code == HttpURLConnection.HTTP_PARTIAL) {
            append = true;
        } else if (existing > 0 && code == HttpURLConnection.HTTP_OK) {
            // Server ignored Range: restart.
            if (!part.delete()) throw new IOException("Cannot restart the download");
            existing = 0;
        } else if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
            connection.disconnect();
            throw new IOException("HTTP " + code + " while downloading " + url);
        }

        long contentLength = connection.getContentLengthLong();
        long total = contentLength > 0 ? existing + contentLength : -1;
        MessageDigest digest = newDigest();
        if (append && existing > 0) {
            // The digest must cover the whole file; hash the already downloaded part.
            hashFile(part, digest);
        }

        InputStream in = connection.getInputStream();
        OutputStream out = new FileOutputStream(part, append);
        long downloaded = existing;
        long lastReport = 0L;
        try {
            byte[] buffer = new byte[128 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (cancelToken != null) cancelToken.check();
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
                downloaded += read;
                long now = System.currentTimeMillis();
                if (progress != null && (now - lastReport > 250 || (total > 0 && downloaded >= total))) {
                    progress.onProgress(downloaded, total);
                    lastReport = now;
                }
            }
            out.flush();
        } finally {
            IOUtils.closeQuietly(out);
            IOUtils.closeQuietly(in);
            connection.disconnect();
        }

        String actualSha = org.alr.util.Hex.encode(digest.digest());
        if (expectedSha256 != null && expectedSha256.length() > 0
                && !expectedSha256.toLowerCase(Locale.US).equals(actualSha)) {
            //noinspection ResultOfMethodCallIgnored
            part.delete();
            throw new IOException("Incorrect SHA-256 checksum.\nExpected: " + expectedSha256
                    + "\nObtenido: " + actualSha);
        }
        if (destination.exists() && !destination.delete()) {
            throw new IOException("Cannot replace " + destination);
        }
        if (!part.renameTo(destination)) {
            throw new IOException("Cannot finalize " + destination);
        }
        if (progress != null) progress.onProgress(downloaded, downloaded);
        return new Result(destination, actualSha, downloaded);
    }

    private static HttpURLConnection open(String url, Map<String, String> headers, long rangeStart)
            throws IOException {
        String current = url;
        for (int redirects = 0; redirects < 8; redirects++) {
            URL parsed = new URL(current);
            HttpURLConnection c = (HttpURLConnection) parsed.openConnection();
            c.setConnectTimeout(CONNECT_TIMEOUT);
            c.setReadTimeout(READ_TIMEOUT);
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", USER_AGENT);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (rangeStart > 0) c.setRequestProperty("Range", "bytes=" + rangeStart + "-");
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    c.setRequestProperty(e.getKey(), e.getValue());
                }
            }
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = c.getHeaderField("Location");
                c.disconnect();
                if (location == null) throw new IOException("Redirección sin Location");
                if (location.startsWith("/")) {
                    URL base = new URL(current);
                    location = base.getProtocol() + "://" + base.getHost()
                            + (base.getPort() > 0 ? ":" + base.getPort() : "") + location;
                }
                current = location;
                continue;
            }
            return c;
        }
        throw new IOException("Demasiadas redirecciones");
    }

    private static MessageDigest newDigest() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 not available", e);
        }
    }

    private static void hashFile(File file, MessageDigest digest) throws IOException {
        InputStream in = new FileInputStream(file);
        try {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) digest.update(buffer, 0, read);
        } finally {
            IOUtils.closeQuietly(in);
        }
    }
}
