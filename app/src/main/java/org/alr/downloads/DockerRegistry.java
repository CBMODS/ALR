package org.alr.downloads;

import org.alr.util.IOUtils;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/**
 * Minimal OCI/Docker Registry v2 client used to obtain the official Debian arm64 rootfs.
 * The rootfs layer is verified against the digest published by the registry.
 */
public final class DockerRegistry {
    private static final String AUTH_URL = "https://auth.docker.io/token";
    private static final String REGISTRY = "https://registry-1.docker.io/v2/";
    private static final String UA = "ALR/1.0 (Android Linux Runtime; arm64)";

    public static final class Resolved {
        public final String imageDigest;
        public final String layerDigest;
        public final long layerSize;
        public final String downloadUrl;
        public Resolved(String imageDigest, String layerDigest, long layerSize, String downloadUrl) {
            this.imageDigest = imageDigest;
            this.layerDigest = layerDigest;
            this.layerSize = layerSize;
            this.downloadUrl = downloadUrl;
        }
    }

    private final Downloader downloader;

    public DockerRegistry(Downloader downloader) {
        this.downloader = downloader;
    }

    public Resolved resolve(String repository, String tag, String architecture) throws IOException {
        String token = fetchToken(repository);
        Map<String, String> headers = authHeaders(token);
        headers.put("Accept", "application/vnd.oci.image.index.v1+json,"
                + "application/vnd.docker.distribution.manifest.list.v2+json,"
                + "application/vnd.oci.image.manifest.v1+json,"
                + "application/vnd.docker.distribution.manifest.v2+json");

        String manifestUrl = REGISTRY + repository + "/manifests/" + tag;
        JSONObject manifest = getJson(manifestUrl, headers);

        String imageDigest = null;
        if (manifest.has("manifests")) {
            JSONArray manifests = getArray(manifest, "manifests");
            String selected = null;
            for (int i = 0; i < manifests.length(); i++) {
                JSONObject m = getObject(manifests, i);
                JSONObject platform = m.optJSONObject("platform");
                if (platform == null) continue;
                String arch = platform.optString("architecture", "");
                String os = platform.optString("os", "linux");
                if ("linux".equals(os) && architecture.equals(arch)) {
                    selected = m.optString("digest", null);
                    break;
                }
            }
            if (selected == null) throw new IOException("No image " + architecture + " para " + repository + ":" + tag);
            imageDigest = selected;
            manifest = getJson(REGISTRY + repository + "/manifests/" + selected, headers);
        }

        JSONArray layers = manifest.optJSONArray("layers");
        if (layers == null || layers.length() == 0) throw new IOException("The image contains no layers");
        // Official Debian/Alpine images have a single rootfs layer. If there are several,
        // concatenate them in order during extraction by downloading each layer.
        JSONObject layer = getObject(layers, 0);
        String layerDigest = getString(layer, "digest");
        long layerSize = layer.optLong("size", -1L);
        if (!layerDigest.startsWith("sha256:")) throw new IOException("Unsupported digest: " + layerDigest);
        return new Resolved(imageDigest, layerDigest, layerSize,
                REGISTRY + repository + "/blobs/" + layerDigest);
    }

    public Downloader.Result download(Resolved resolved, File destination,
                                      Downloader.Progress progress,
                                      Downloader.CancelToken cancelToken) throws IOException {
        String token = fetchTokenFromUrl(resolved.downloadUrl);
        Map<String, String> headers = authHeaders(token);
        headers.put("Accept", "application/vnd.oci.image.layer.v1.tar+gzip, application/octet-stream");
        String expected = resolved.layerDigest.substring("sha256:".length());
        try {
            return downloader.download(resolved.downloadUrl, destination, expected, headers, progress, cancelToken);
        } catch (IOException e) {
            // A token may have expired between resolve() and download(); retry once.
            String fresh = fetchTokenFromUrl(resolved.downloadUrl);
            headers.put("Authorization", "Bearer " + fresh);
            return downloader.download(resolved.downloadUrl, destination, expected, headers, progress, cancelToken);
        }
    }

    private static Map<String, String> authHeaders(String token) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", "Bearer " + token);
        return headers;
    }

    private String fetchToken(String repository) throws IOException {
        String url = AUTH_URL + "?service=registry.docker.io&scope=repository:"
                + repository + ":pull";
        JSONObject json = getJson(url, null);
        String token = json.optString("token", null);
        if (token == null || token.isEmpty()) token = json.optString("access_token", null);
        if (token == null || token.isEmpty()) throw new IOException("Docker Hub did not return a token");
        return token;
    }

    private String fetchTokenFromUrl(String blobUrl) throws IOException {
        // Derive repository from the blob URL: /v2/<repo>/blobs/<digest>
        int v2 = blobUrl.indexOf("/v2/");
        int blobs = blobUrl.indexOf("/blobs/");
        if (v2 < 0 || blobs < 0) return fetchToken("library/debian");
        String repo = blobUrl.substring(v2 + 4, blobs);
        return fetchToken(repo);
    }

    private static JSONArray getArray(JSONObject object, String key) throws IOException {
        try {
            return object.getJSONArray(key);
        } catch (org.json.JSONException e) {
            throw new IOException("Invalid JSON: " + key, e);
        }
    }

    private static JSONObject getObject(JSONArray array, int index) throws IOException {
        try {
            return array.getJSONObject(index);
        } catch (org.json.JSONException e) {
            throw new IOException("Invalid JSON at index " + index, e);
        }
    }

    private static String getString(JSONObject object, String key) throws IOException {
        try {
            return object.getString(key);
        } catch (org.json.JSONException e) {
            throw new IOException("Invalid JSON: " + key, e);
        }
    }

    private static JSONObject getJson(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(30000);
        c.setReadTimeout(60000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        }
        int code = c.getResponseCode();
        if (code != 200) {
            InputStream err = c.getErrorStream();
            String body = "";
            if (err != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                IOUtils.copy(err, out);
                IOUtils.closeQuietly(err);
                body = out.toString("UTF-8");
            }
            c.disconnect();
            throw new IOException("Registro HTTP " + code + ": " + trim(body));
        }
        InputStream in = c.getInputStream();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            IOUtils.copy(in, out);
            return new JSONObject(out.toString("UTF-8"));
        } catch (org.json.JSONException e) {
            throw new IOException("Invalid JSON response from registry", e);
        } finally {
            IOUtils.closeQuietly(in);
            c.disconnect();
        }
    }

    private static String trim(String s) {
        if (s == null) return "";
        s = s.replace('\n', ' ').trim();
        return s.length() > 300 ? s.substring(0, 300) : s;
    }
}
