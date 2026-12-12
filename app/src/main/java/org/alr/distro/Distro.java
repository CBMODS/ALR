package org.alr.distro;

/** Immutable description of a supported Linux distribution. */
public final class Distro {
    public static final String KIND_TARBALL = "tarball";
    public static final String KIND_DOCKER = "docker";

    public final String id;
    public final String displayName;
    public final String version;
    public final String description;
    public final String kind;
    public final String url;
    public final String sha256;
    public final long sizeHint;
    public final String registryRepo;
    public final String registryTag;
    public final String registryArch;
    public final String defaultShell;
    public final String packageManager;

    private Distro(Builder b) {
        this.id = b.id;
        this.displayName = b.displayName;
        this.version = b.version;
        this.description = b.description;
        this.kind = b.kind;
        this.url = b.url;
        this.sha256 = b.sha256;
        this.sizeHint = b.sizeHint;
        this.registryRepo = b.registryRepo;
        this.registryTag = b.registryTag;
        this.registryArch = b.registryArch;
        this.defaultShell = b.defaultShell;
        this.packageManager = b.packageManager;
    }

    public boolean isDocker() { return KIND_DOCKER.equals(kind); }

    public static final class Builder {
        private String id;
        private String displayName;
        private String version = "";
        private String description = "";
        private String kind = KIND_TARBALL;
        private String url;
        private String sha256;
        private long sizeHint;
        private String registryRepo;
        private String registryTag;
        private String registryArch = "arm64";
        private String defaultShell = "/bin/sh";
        private String packageManager = "";

        public Builder id(String v) { id = v; return this; }
        public Builder displayName(String v) { displayName = v; return this; }
        public Builder version(String v) { version = v; return this; }
        public Builder description(String v) { description = v; return this; }
        public Builder kind(String v) { kind = v; return this; }
        public Builder url(String v) { url = v; return this; }
        public Builder sha256(String v) { sha256 = v; return this; }
        public Builder sizeHint(long v) { sizeHint = v; return this; }
        public Builder registryRepo(String v) { registryRepo = v; return this; }
        public Builder registryTag(String v) { registryTag = v; return this; }
        public Builder registryArch(String v) { registryArch = v; return this; }
        public Builder defaultShell(String v) { defaultShell = v; return this; }
        public Builder packageManager(String v) { packageManager = v; return this; }
        public Distro build() { return new Distro(this); }
    }
}
