package com.android.cts.kitsunebihome;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;

/** Pure, fail-closed diagnostics. No package exemptions and no screen-on/interactive heuristic. */
final class RebootScreenGuard {
    enum State { HELD, CLEAR, UNKNOWN }
    enum Command {
        POWER("dumpsys power"), WINDOW("dumpsys window");
        final String shell;
        Command(String shell) { this.shell = shell; }
    }
    static final int OUTPUT_LIMIT = 1024 * 1024;
    static final long BUDGET_MS = 4500;
    static final class Reply {
        final String output;
        final boolean complete;
        Reply(String output, boolean complete) { this.output = output; this.complete = complete; }
    }
    static final class Result {
        final State state;
        final String reason;
        Result(State state, String reason) { this.state = state; this.reason = reason; }
        boolean clear() { return state == State.CLEAR; }
    }
    interface Clock { long now(); }
    /** Implementations must enforce remainingMs and OUTPUT_LIMIT and abort on capability revocation. */
    interface Transport extends AutoCloseable {
        boolean allowed();
        Reply read(Command command, long remainingMs) throws Exception;
        void close();
    }
    private RebootScreenGuard() {}
    static Result unknown(String reason) { return new Result(State.UNKNOWN, reason); }
    static Result sample(Transport transport, Clock clock) {
        if (transport == null || clock == null) return unknown("Diagnostics unavailable");
        long start = clock.now();
        try {
            if (!transport.allowed()) return unknown("Diagnostics unavailable");
            Reply power = transport.read(Command.POWER, BUDGET_MS);
            long elapsed = clock.now() - start;
            if (elapsed < 0 || elapsed >= BUDGET_MS) return unknown("Diagnostics timed out");
            if (!transport.allowed()) return unknown("Diagnostics revoked");
            Reply window = transport.read(Command.WINDOW, BUDGET_MS - elapsed);
            elapsed = clock.now() - start;
            if (elapsed < 0 || elapsed >= BUDGET_MS) return unknown("Diagnostics timed out");
            if (!transport.allowed()) return unknown("Diagnostics revoked");
            return evaluate(power, window);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return unknown("Diagnostics interrupted");
        } catch (Exception | LinkageError e) {
            return unknown("Diagnostics unavailable");
        } finally { transport.close(); }
    }
    static Result evaluate(Reply power, Reply window) {
        State p = parsePower(power), w = parseWindow(window);
        // Known held evidence always defers, even if the other service is unavailable.
        if (p == State.HELD || w == State.HELD)
            return new Result(State.HELD, "A screen wake lock is held");
        if (p != State.CLEAR || w != State.CLEAR)
            return unknown("Screen wake-lock diagnostics incomplete or unsupported");
        return new Result(State.CLEAR, "No screen wake lock in these snapshots");
    }
    private static boolean usable(Reply reply) {
        if (reply == null || !reply.complete || reply.output == null
                || reply.output.length() == 0 || reply.output.length() > OUTPUT_LIMIT
                || !reply.output.endsWith("\n")) return false;
        String text = reply.output.toLowerCase(Locale.ROOT);
        if (text.contains("permission denial") || text.contains("permission denied")
                || text.contains("securityexception") || text.contains("not allowed")
                || text.contains("can't find service") || text.contains("cannot find service")
                || text.contains("dump timeout") || text.contains("dump timed out")
                || text.contains("dumping timed out") || text.contains("service dump timeout")
                || text.contains("exception occurred while dumping")
                || text.contains("truncated")) return false;
        for (int i = 0; i < reply.output.length(); i++) {
            char c = reply.output.charAt(i);
            if ((c < 32 && c != '\n' && c != '\r' && c != '\t') || c == '\ufffd') return false;
        }
        return true;
    }
    private static final Pattern COUNT = Pattern.compile("Wake Locks: size=([0-9]{1,6})");
    private static final Pattern ROW = Pattern.compile(
            "([A-Z_]+) +'.*'.* \\(uid=[0-9]+(?: [^\\r\\n]*)?\\)");
    static State parsePower(Reply reply) {
        if (!usable(reply)) return State.UNKNOWN;
        String[] lines = reply.output.split("\n", -1);
        int header = 0, section = -1, expected = -1, end = -1, count = 0;
        boolean held = false, bad = false;
        for (int i = 0; i < lines.length; i++) {
            String s = lines[i].trim();
            if ("POWER MANAGER (dumpsys power)".equals(s)) header++;
            Matcher m = COUNT.matcher(s);
            if (m.matches()) {
                if (section >= 0) return State.UNKNOWN;
                section = i; expected = Integer.parseInt(m.group(1));
            } else if (s.startsWith("Wake Locks:")) return State.UNKNOWN;
            if (section >= 0 && i > section && end < 0) {
                if (s.matches("Suspend Blockers: size=[0-9]{1,6}")) { end = i; continue; }
                if (s.isEmpty()) continue;
                Matcher row = ROW.matcher(s);
                if (!row.matches()) { bad = true; continue; }
                count++;
                String level = row.group(1);
                if ("FULL_WAKE_LOCK".equals(level) || "SCREEN_BRIGHT_WAKE_LOCK".equals(level)
                        || "SCREEN_DIM_WAKE_LOCK".equals(level)) held = true;
                else if (!"PARTIAL_WAKE_LOCK".equals(level)
                        && !"PROXIMITY_SCREEN_OFF_WAKE_LOCK".equals(level)
                        && !"DOZE_WAKE_LOCK".equals(level) && !"DRAW_WAKE_LOCK".equals(level)) bad = true;
            }
        }
        if (header != 1 || section < 0 || end < 0 || bad || count != expected) return State.UNKNOWN;
        return held ? State.HELD : State.CLEAR;
    }
    private static final String DISPLAY_SECTION = "WINDOW MANAGER DISPLAY CONTENTS (dumpsys window displays)";
    private static final String WINDOWS_SECTION = "WINDOW MANAGER WINDOWS (dumpsys window windows)";
    private static final Pattern DISPLAY = Pattern.compile("Display: mDisplayId=([0-9]+)(?: \\(organized\\))?");
    private static final Pattern HOLDER = Pattern.compile("Window\\{[^{}\\r\\n]+\\}");
    static State parseWindow(Reply reply) {
        if (!usable(reply)) return State.UNKNOWN;
        String[] lines = reply.output.split("\n", -1);
        boolean in = false, ended = false, held = false, holder = false;
        int displays = 0, sections = 0, windows = 0;
        Set<String> ids = new HashSet<String>();
        for (String line : lines) {
            String s = line.trim();
            if (DISPLAY_SECTION.equals(s)) {
                if (++sections != 1) return State.UNKNOWN;
                in = true; continue;
            }
            if (WINDOWS_SECTION.equals(s)) {
                windows++;
                if (in && displays > 0 && holder) { in=false; ended=true; }
                if (!ended || in) return State.UNKNOWN;
            }
            if (!in) continue;
            if (s.startsWith("WINDOW MANAGER ")) {
                if (displays == 0 || !holder) return State.UNKNOWN;
                in = false; ended = true; continue;
            }
            Matcher display = DISPLAY.matcher(s);
            if (display.matches()) {
                if (displays > 0 && !holder) return State.UNKNOWN;
                if (!ids.add(display.group(1))) return State.UNKNOWN;
                displays++; holder = false;
            } else if (s.startsWith("Display:")) return State.UNKNOWN;
            if (s.startsWith("mHoldScreenWindow=")) {
                if (displays == 0 || holder) return State.UNKNOWN;
                String value = s.substring("mHoldScreenWindow=".length());
                if (!"null".equals(value)) {
                    if (!HOLDER.matcher(value).matches()) return State.UNKNOWN;
                    held = true;
                }
                holder = true;
            }
        }
        if (sections != 1 || !ended || in || windows != 1 || displays == 0) return State.UNKNOWN;
        return held ? State.HELD : State.CLEAR;
    }
    /** Strict UTF-8 and bounded bytes, so a decoding replacement cannot conceal malformed output. */
    static String decode(byte[] bytes) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
    }
    static String boundedText(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = input.read(buffer)) != -1) {
            if (n == 0 || n > OUTPUT_LIMIT - out.size()) throw new IOException("Diagnostic size limit");
            out.write(buffer, 0, n);
        }
        return decode(out.toByteArray());
    }
    /** shell-v2 framing read directly, before payload allocation. dadb readAll/read() is unbounded. */
    static Reply readShellV2(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int total = 0, packets = 0;
        while (++packets <= 32768) {
            int id = input.read();
            if (id < 0) throw new EOFException("Missing shell exit");
            long length = 0;
            for (int i = 0; i < 4; i++) {
                int b = input.read(); if (b < 0) throw new EOFException("Shell header");
                length |= (long)b << (8 * i);
            }
            if (id == 3) {
                if (length != 1) throw new IOException("Shell exit framing");
                int exit = input.read();
                if (exit < 0) throw new EOFException("Shell exit");
                return new Reply(decode(out.toByteArray()), exit == 0);
            }
            if ((id != 1 && id != 2) || length > OUTPUT_LIMIT - total)
                throw new IOException("Diagnostic frame limit");
            if (id == 2 && length != 0) throw new IOException("Diagnostic stderr");
            total += (int) length;
            byte[] buffer = new byte[4096];
            while (length > 0) {
                int n = input.read(buffer, 0, (int)Math.min(buffer.length, length));
                if (n <= 0) throw new EOFException("Shell payload");
                out.write(buffer, 0, n); length -= n;
            }
        }
        throw new IOException("Too many shell frames");
    }
}
