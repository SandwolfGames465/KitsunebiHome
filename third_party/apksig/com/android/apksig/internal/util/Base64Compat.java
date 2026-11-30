/*
 * Kitsunebi patch: minimal standard (RFC 4648, padded) Base64 so apksig 3.0.0 runs on API 21,
 * where java.util.Base64 (API 26) does not exist. Licensed Apache-2.0 like the rest of apksig.
 */
package com.android.apksig.internal.util;

public final class Base64Compat {
    private static final char[] ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    private Base64Compat() {}

    public static String encodeToString(byte[] in) {
        StringBuilder sb = new StringBuilder((in.length + 2) / 3 * 4);
        for (int i = 0; i < in.length; i += 3) {
            int b0 = in[i] & 0xff;
            int b1 = i + 1 < in.length ? in[i + 1] & 0xff : 0;
            int b2 = i + 2 < in.length ? in[i + 2] & 0xff : 0;
            sb.append(ALPHA[b0 >> 2]);
            sb.append(ALPHA[((b0 & 3) << 4) | (b1 >> 4)]);
            sb.append(i + 1 < in.length ? ALPHA[((b1 & 15) << 2) | (b2 >> 6)] : '=');
            sb.append(i + 2 < in.length ? ALPHA[b2 & 63] : '=');
        }
        return sb.toString();
    }

    /** Strict decode like java.util.Base64.getDecoder(): throws IllegalArgumentException on bad input. */
    public static byte[] decode(String s) {
        int len = s.length();
        if (len % 4 != 0) throw new IllegalArgumentException("Input length not a multiple of 4");
        int pad = 0;
        if (len > 0 && s.charAt(len - 1) == '=') pad++;
        if (len > 1 && s.charAt(len - 2) == '=') pad++;
        byte[] out = new byte[len / 4 * 3 - pad];
        int o = 0;
        for (int i = 0; i < len; i += 4) {
            int acc = 0;
            int n = 0;
            for (int j = 0; j < 4; j++) {
                char c = s.charAt(i + j);
                int v;
                if (c >= 'A' && c <= 'Z') v = c - 'A';
                else if (c >= 'a' && c <= 'z') v = c - 'a' + 26;
                else if (c >= '0' && c <= '9') v = c - '0' + 52;
                else if (c == '+') v = 62;
                else if (c == '/') v = 63;
                else if (c == '=' && i + 4 == len && j >= 2) { v = 0; n++; }
                else throw new IllegalArgumentException("Illegal base64 character " + (int) c);
                acc = (acc << 6) | v;
            }
            if (n > 0 && (i + 4 != len)) throw new IllegalArgumentException("pad");
            if (o < out.length) out[o++] = (byte) (acc >> 16);
            if (o < out.length) out[o++] = (byte) (acc >> 8);
            if (o < out.length) out[o++] = (byte) acc;
        }
        return out;
    }
}
