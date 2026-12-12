package org.apache.commons.lang3;

/**
 * Minimal compatibility shim for commons-lang3's ArrayFill, which is referenced
 * by several commons-compress classes (TarArchiveOutputStream, BinaryTree,
 * HuffmanDecoder, LZ77Compressor).
 *
 * Only the primitive-array overloads are exercised by ALR's code paths; they are
 * implemented with Arrays.fill so behaviour matches the upstream contract of
 * returning the same array instance that was passed in.
 */
public final class ArrayFill {

    private ArrayFill() {
    }

    public static boolean[] fill(final boolean[] a, final boolean v) {
        java.util.Arrays.fill(a, v);
        return a;
    }

    public static byte[] fill(final byte[] a, final byte v) {
        java.util.Arrays.fill(a, v);
        return a;
    }

    public static char[] fill(final char[] a, final char v) {
        java.util.Arrays.fill(a, v);
        return a;
    }

    public static double[] fill(final double[] a, final double v) {
        java.util.Arrays.fill(a, v);
        return a;
    }

    public static float[] fill(final float[] a, final float v) {
        java.util.Arrays.fill(a, v);
        return a;
    }

    public static int[] fill(final int[] a, final int v) {
        java.util.Arrays.fill(a, v);
        return a;
    }

    public static long[] fill(final long[] a, final long v) {
        java.util.Arrays.fill(a, v);
        return a;
    }

    public static short[] fill(final short[] a, final short v) {
        java.util.Arrays.fill(a, v);
        return a;
    }

    public static <T> T[] fill(final T[] a, final T v) {
        java.util.Arrays.fill(a, v);
        return a;
    }
}
