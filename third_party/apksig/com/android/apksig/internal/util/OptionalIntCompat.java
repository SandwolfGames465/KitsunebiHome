/* Apache-2.0. API21 equivalent of the four OptionalInt operations used by apksig. */
package com.android.apksig.internal.util;
public final class OptionalIntCompat {
    private final boolean present;
    private final int value;
    private OptionalIntCompat(boolean present, int value) { this.present = present; this.value = value; }
    public static OptionalIntCompat empty() { return new OptionalIntCompat(false, 0); }
    public static OptionalIntCompat of(int value) { return new OptionalIntCompat(true, value); }
    public boolean isPresent() { return present; }
    public int getAsInt() {
        if (!present) throw new java.util.NoSuchElementException("No value present");
        return value;
    }
}
