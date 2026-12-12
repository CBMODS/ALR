/*
 * fixexec.c - LD_PRELOAD shim that lets the JVM run inside proot containers on
 * Android, where the kernel/SELinux/seccomp policy denies the RW -> RWX
 * mprotect() transition with EACCES, so every JVM dies at startup with:
 *
 *   Error occurred during initialization of VM
 *   Failed to mark memory page as executable - check if grsecurity/PaX is enabled
 *
 * The shim is FREESTANDING: raw aarch64 syscalls, no libc dependency at all
 * (-nostdlib, no DT_NEEDED), so the same binary works inside glibc distros
 * (Ubuntu/Debian/Fedora), musl distros (Alpine) and bionic. Only page size and
 * (optionally) errno are resolved through weak libc symbols.
 *
 * Strategy, only when the caller ADDS PROT_EXEC and the kernel refused it:
 *   1. scratch = mmap(total, RW, anon)
 *   2. mprotect(region, RW)              (make it readable)
 *   3. copy region -> scratch
 *   4. mmap(region, total, RWX, MAP_FIXED)   (atomic replace, SAME address)
 *   5. copy scratch -> region
 * The remap must stay at the same address because JIT code holds pc-relative
 * references. If step 4 fails, the original mapping and its data survive.
 * Everything else is a plain passthrough.
 *
 * Build: scripts/build_native.sh -> app/src/main/assets/native/fixexec.so
 * Based on the approach of lidanthedev/Acode-fixexec (GPL-3.0).
 */
#if !defined(__aarch64__)
#error "fixexec.c targets aarch64 only"
#endif

typedef unsigned long ulong;
typedef long slong;

#define SYS_munmap    215
#define SYS_mprotect  226
#define SYS_mmap      222

#define PROT_READ   1
#define PROT_WRITE  2
#define PROT_EXEC   4

#define MAP_PRIVATE        0x02
#define MAP_FIXED          0x10
#define MAP_ANONYMOUS      0x20

#define AT_PAGESZ 6

static slong sys6(slong n, slong a, slong b, slong c, slong d, slong e, slong f)
{
    register slong x8 __asm__("x8") = n;
    register slong x0 __asm__("x0") = a;
    register slong x1 __asm__("x1") = b;
    register slong x2 __asm__("x2") = c;
    register slong x3 __asm__("x3") = d;
    register slong x4 __asm__("x4") = e;
    register slong x5 __asm__("x5") = f;
    __asm__ volatile("svc #0"
                     : "+r"(x0)
                     : "r"(x8), "r"(x1), "r"(x2), "r"(x3), "r"(x4), "r"(x5)
                     : "memory");
    return x0;
}

static int is_err(slong r) { return r < 0 && r > -4096; }

static void *g_mmap(void *addr, ulong len, int prot, int flags)
{
    slong r = sys6(SYS_mmap, (slong)addr, (slong)len, prot, flags, -1, 0);
    return is_err(r) ? (void *)-1 : (void *)r;
}

static int g_unmap(void *addr, ulong len)
{
    return (int)sys6(SYS_munmap, (slong)addr, (slong)len, 0, 0, 0, 0);
}

static int g_protect(void *addr, ulong len, int prot)
{
    return (int)sys6(SYS_mprotect, (slong)addr, (slong)len, prot, 0, 0, 0);
}

static void g_copy(void *dst, const void *src, ulong n)
{
    unsigned char *d = (unsigned char *)dst;
    const unsigned char *s = (const unsigned char *)src;
    while (n--)
        *d++ = *s++;
}

extern ulong getauxval(ulong) __attribute__((weak));

static ulong page_size(void)
{
    ulong v = 0;
    if (getauxval)
        v = getauxval(AT_PAGESZ);
    if (v < 1024 || (v & (v - 1)))
        v = 4096;
    return v;
}

__attribute__((visibility("default")))
int mprotect(void *addr, ulong len, int prot)
{
    int r = g_protect(addr, len, prot);

    /* Normal case, or a hardening that is not about exec: pure passthrough. */
    if (r == 0 || !(prot & PROT_EXEC))
        return r;

    ulong ps = page_size();
    ulong start = (ulong)addr & ~(ps - 1);
    ulong end = ((ulong)addr + len + ps - 1) & ~(ps - 1);
    if (end <= start)
        return r;
    ulong total = end - start;

    void *scratch = g_mmap((void *)0, total, PROT_READ | PROT_WRITE,
                           MAP_PRIVATE | MAP_ANONYMOUS);
    if (scratch == (void *)-1)
        return r;

    /* Make sure the source is readable; ignore failure (region may be odd). */
    g_protect((void *)start, total, PROT_READ | PROT_WRITE);
    g_copy(scratch, (void *)start, total);

    void *m = g_mmap((void *)start, total, PROT_READ | PROT_WRITE | PROT_EXEC,
                     MAP_PRIVATE | MAP_ANONYMOUS | MAP_FIXED);
    if (m == (void *)-1) {
        g_unmap(scratch, total);
        return r; /* original mapping is untouched */
    }

    g_copy((void *)start, scratch, total);
    g_unmap(scratch, total);
    return 0;
}
