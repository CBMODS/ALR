package org.alr.distro;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Catalogue of distributions shipped by ALR. ARM64 only. */
public final class DistroRegistry {

    private static final List<Distro> DISTROS;

    static {
        List<Distro> list = new ArrayList<>();
        list.add(new Distro.Builder()
                .id("alpine")
                .displayName("Alpine Linux")
                .version("3.23.8")
                .description("Minirootfs oficial de Alpine Linux (musl, APK).")
                .kind(Distro.KIND_TARBALL)
                .url("https://dl-cdn.alpinelinux.org/alpine/v3.23/releases/aarch64/alpine-minirootfs-3.23.8-aarch64.tar.gz")
                .sha256("3f1bd6811370264cc363bb991ff15ac67621b239ea6e25ff2eb22af3d0641473")
                .sizeHint(4027855L)
                .defaultShell("/bin/sh")
                .packageManager("apk")
                .build());
        list.add(new Distro.Builder()
                .id("debian")
                .displayName("Debian GNU/Linux")
                .version("13 (trixie)")
                .description("RootFS oficial de Debian para arm64v8 (APT).")
                .kind(Distro.KIND_DOCKER)
                .registryRepo("library/debian")
                .registryTag("trixie")
                .registryArch("arm64")
                .defaultShell("/bin/bash")
                .packageManager("apt")
                .sizeHint(55L * 1024L * 1024L)
                .build());
        list.add(new Distro.Builder()
                .id("ubuntu")
                .displayName("Ubuntu")
                .version("24.04 LTS (noble)")
                .description("Ubuntu Base oficial (glibc, APT). Compatible con Ghidra, JDK y flujos REA.")
                .kind(Distro.KIND_DOCKER)
                .registryRepo("library/ubuntu")
                .registryTag("24.04")
                .registryArch("arm64")
                .defaultShell("/bin/bash")
                .packageManager("apt")
                .sizeHint(28964379L)
                .build());
        list.add(new Distro.Builder()
                .id("kali")
                .displayName("Kali Linux")
                .version("rolling")
                .description("Kali Linux rolling (glibc, APT), orientada a seguridad y análisis. Compatible con Ghidra y REA.")
                .kind(Distro.KIND_DOCKER)
                .registryRepo("kalilinux/kali-rolling")
                .registryTag("latest")
                .registryArch("arm64")
                .defaultShell("/bin/bash")
                .packageManager("apt")
                .sizeHint(53217108L)
                .build());
        list.add(new Distro.Builder()
                .id("fedora")
                .displayName("Fedora Linux")
                .version("43")
                .description("Fedora Linux oficial (glibc, DNF). Compatible con Ghidra, JDK y flujos REA.")
                .kind(Distro.KIND_DOCKER)
                .registryRepo("library/fedora")
                .registryTag("43")
                .registryArch("arm64")
                .defaultShell("/bin/bash")
                .packageManager("dnf")
                .sizeHint(65486316L)
                .build());
        list.add(new Distro.Builder()
                .id("lubuntu")
                .displayName("Lubuntu")
                .version("24.04 LTS (noble) + LXQt")
                .description("Ubuntu 24.04 arm64 con entorno ligero LXQt (APT). Bajo consumo de RAM.")
                .kind(Distro.KIND_DOCKER)
                .registryRepo("library/ubuntu")
                .registryTag("24.04")
                .registryArch("arm64")
                .defaultShell("/bin/bash")
                .packageManager("apt")
                .sizeHint(28964379L)
                .build());
        list.add(new Distro.Builder()
                .id("arch")
                .displayName("Arch Linux ARM")
                .version("rolling (ALARM)")
                .description("Arch Linux ARM aarch64 oficial (pacman, rolling). Compatible con Ghidra y REA.")
                .kind(Distro.KIND_TARBALL)
                .url("http://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz")
                .sha256(null)
                .sizeHint(430L * 1024L * 1024L)
                .defaultShell("/bin/bash")
                .packageManager("pacman")
                .build());
        list.add(new Distro.Builder()
                .id("blackarch")
                .displayName("BlackArch Linux")
                .version("rolling (ALARM base)")
                .description("Base Arch Linux ARM + repositorio BlackArch aarch64 (seguridad y reversing).")
                .kind(Distro.KIND_TARBALL)
                .url("http://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz")
                .sha256(null)
                .sizeHint(430L * 1024L * 1024L)
                .defaultShell("/bin/bash")
                .packageManager("pacman")
                .build());
        list.add(new Distro.Builder()
                .id("void")
                .displayName("Void Linux")
                .version("rolling (glibc)")
                .description("Void Linux ROOTFS aarch64 glibc (XBPS). Ligero y sin systemd.")
                .kind(Distro.KIND_TARBALL)
                .url("https://repo-default.voidlinux.org/live/current/void-aarch64-ROOTFS-20250202.tar.xz")
                .sha256(null)
                .sizeHint(90L * 1024L * 1024L)
                .defaultShell("/bin/bash")
                .packageManager("xbps")
                .build());
        list.add(new Distro.Builder()
                .id("opensuse")
                .displayName("openSUSE Tumbleweed")
                .version("20261207")
                .description("openSUSE Tumbleweed aarch64 oficial (zypper, rolling). Compatible con Ghidra y REA.")
                .kind(Distro.KIND_TARBALL)
                .url("https://download.opensuse.org/ports/aarch64/tumbleweed/appliances/openSUSE-Tumbleweed-20261207.aarch64-5.19-Snapshot20261207.tar.xz")
                .sha256("def1f6ebc706d45030e2befb98d2e522fd98fdb67e23935863c9168a971768c0")
                .sizeHint(210L * 1024L * 1024L)
                .defaultShell("/bin/bash")
                .packageManager("zypper")
                .build());
        DISTROS = Collections.unmodifiableList(list);
    }

    private DistroRegistry() {}

    public static List<Distro> all() { return DISTROS; }

    public static Distro get(String id) {
        if (id == null) return null;
        for (Distro d : DISTROS) if (d.id.equals(id)) return d;
        return null;
    }
}
