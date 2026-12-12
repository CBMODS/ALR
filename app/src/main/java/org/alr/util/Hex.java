package org.alr.util;

public final class Hex {
    private static final char[] DIGITS = "0123456789abcdef".toCharArray();

    private Hex() {}

    public static String encode(byte[] data) {
        char[] out = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int value = data[i] & 0xFF;
            out[i * 2] = DIGITS[value >>> 4];
            out[i * 2 + 1] = DIGITS[value & 0x0F];
        }
        return new String(out);
    }

    public static byte[] decode(String text) {
        if (text == null || (text.length() & 1) != 0) throw new IllegalArgumentException("Bad hex");
        byte[] out = new byte[text.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) ((Character.digit(text.charAt(i * 2), 16) << 4)
                    | Character.digit(text.charAt(i * 2 + 1), 16));
        }
        return out;
    }
}
