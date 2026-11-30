/* Apache-2.0. API21 adapter to Android's maintained Base64 implementation.
 * Explicit alphabet validation preserves java.util.Base64.getDecoder strictness.
 */
package com.android.apksig.internal.util;
public final class Base64Compat {
    private Base64Compat() {}
    public static Encoder getEncoder() { return new Encoder(); }
    public static Decoder getDecoder() { return new Decoder(); }
    public static final class Encoder {
        public String encodeToString(byte[] bytes) {
            return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
        }
    }
    public static final class Decoder {
        public byte[] decode(String value) {
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (!(c >= 'A' && c <= 'Z') && !(c >= 'a' && c <= 'z')
                        && !(c >= '0' && c <= '9') && c != '+' && c != '/' && c != '=') {
                    throw new IllegalArgumentException("Invalid Base64 character");
                }
            }
            return android.util.Base64.decode(value, android.util.Base64.NO_WRAP);
        }
    }
}
