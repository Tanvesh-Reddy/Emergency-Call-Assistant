package app.emergency;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.CRC32;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

/** Single owner, called serially from a worker. Never persist a telephone number or active call. */
final class DailyCalls {
    // Version, local epoch day, boot count, row count, rows, checksum.
    static final int MAX_BYTES = 24 + RepeatCalls.MAX_CALLERS * (32 + 1 + (Policy.MAX_MISSES + 1) * Long.BYTES);
    // Version 2 adds the latest call time for an already-used Meeting exception.
    private static final int VERSION = 2;
    private final Path file, temp;
    private final int boot;
    private final Mac mac;
    private final LinkedHashMap<String, RepeatCalls.History> rows = new LinkedHashMap<>();
    private final RepeatCalls engine;
    private LocalDate day;
    private final boolean bridge;
    private final long window;

    DailyCalls(Path directory, SecretKey key, int boot, LocalDate today, long now, long window)
            throws IOException, GeneralSecurityException {
        this(directory, key, boot, today, now, window, false);
    }

    DailyCalls(Path directory, SecretKey key, int boot, LocalDate today, long now, long window, boolean bridge)
            throws IOException, GeneralSecurityException {
        this.bridge = bridge;
        this.window = window;
        file = directory.resolve("repeat-calls.bin");
        temp = directory.resolve("repeat-calls.tmp");
        this.boot = boot;
        day = today;
        engine = new RepeatCalls(window, rows);
        mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        Files.deleteIfExists(temp);
        if (Files.exists(file)) {
            if (!restore(now)) engine.clear();
            cleanup(today, now);
        }
    }

    private boolean compatible(long savedDay, LocalDate today) {
        long delta = today.toEpochDay() - savedDay;
        return delta == 0 || (bridge && delta == 1);
    }

    private void advance(LocalDate today) {
        if (!today.equals(day)) {
            if (!compatible(day.toEpochDay(), today)) engine.clear();
            day = today;
        }
    }

    RepeatCalls.Alert ringing(long id, String number, LocalDate today, long now) throws IOException {
        return ringing(id, number, today, now, Policy.STANDARD, false);
    }

    RepeatCalls.Alert ringing(long id, String number, LocalDate today, long now,
                              Policy policy, boolean vip) throws IOException {
        advance(today);
        String token = null;
        if (number != null && !number.trim().isEmpty()) {
            token = Base64.getEncoder().encodeToString(mac.doFinal(number.getBytes(StandardCharsets.UTF_8)));
        }
        RepeatCalls.Alert alert = engine.ringing(id, token, now, policy, vip);
        save();
        return alert;
    }

    void watchForAnswer(long id, String number, LocalDate today, long now) throws IOException {
        advance(today);
        String token = Base64.getEncoder().encodeToString(mac.doFinal(number.getBytes(StandardCharsets.UTF_8)));
        if (engine.watchForAnswer(id, token, now)) save();
    }

    void finish(long id, RepeatCalls.Outcome outcome, LocalDate today, long now) throws IOException {
        advance(today);
        engine.finish(id, outcome, now);
        save();
    }

    void cleanup(LocalDate today, long now) throws IOException {
        advance(today);
        engine.expire(now);
        save();
    }

    long nextExpiry() {
        long next = Long.MAX_VALUE;
        for (RepeatCalls.History row : rows.values()) next = Math.min(next, row.oldest() + window);
        return next;
    }

    void clear() throws IOException {
        engine.clear();
        Files.deleteIfExists(file);
        Files.deleteIfExists(temp);
    }

    private void save() throws IOException {
        if (rows.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(VERSION);
        out.writeLong(day.toEpochDay());
        out.writeInt(boot);
        out.writeInt(rows.size());
        for (Map.Entry<String, RepeatCalls.History> row : rows.entrySet()) {
            out.write(Base64.getDecoder().decode(row.getKey()));
            RepeatCalls.History history = row.getValue();
            out.writeLong(history.lastCallAfterTrigger);
            out.writeByte(history.misses.size());
            for (long time : history.misses) out.writeLong(time);
        }
        CRC32 checksum = new CRC32();
        checksum.update(bytes.toByteArray());
        out.writeInt((int) checksum.getValue());
        try {
            Files.write(temp, bytes.toByteArray());
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private boolean restore(long now) throws IOException {
        long size = Files.size(file);
        if (size < 24 || size > MAX_BYTES) return false;
        byte[] bytes = Files.readAllBytes(file);
        CRC32 checksum = new CRC32();
        checksum.update(bytes, 0, bytes.length - 4);
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        try {
            int version = in.readInt();
            if ((version != 1 && version != VERSION) || !compatible(in.readLong(), day)
                    || in.readInt() != boot) return false;
            int count = in.readInt();
            if (count < 1 || count > RepeatCalls.MAX_CALLERS) return false;
            for (int i = 0; i < count; i++) {
                byte[] token = new byte[32];
                in.readFully(token);
                RepeatCalls.History row = new RepeatCalls.History();
                if (version >= 2) row.lastCallAfterTrigger = in.readLong();
                if (row.lastCallAfterTrigger < -1 || row.lastCallAfterTrigger > now) return false;
                int n = in.readUnsignedByte();
                if ((n == 0 && !row.meetingUsed()) || n > Policy.MAX_MISSES) return false;
                ArrayDeque<Long> times = row.misses;
                for (int j = 0; j < n; j++) {
                    long time = in.readLong();
                    if (time < 0 || time > now || (j > 0 && time < times.getLast())) return false;
                    times.addLast(time);
                }
                rows.put(Base64.getEncoder().encodeToString(token), row);
            }
            return rows.size() == count && in.readInt() == (int) checksum.getValue() && in.available() == 0;
        } catch (EOFException truncated) {
            return false;
        }
    }
}
