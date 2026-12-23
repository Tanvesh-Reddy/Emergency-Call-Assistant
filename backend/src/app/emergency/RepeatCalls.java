package app.emergency;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** One instance per device session. Input times use Android elapsedRealtime(). */
public final class RepeatCalls {
    public enum Alert { NONE, SHORT, UNTIL_CALL_END }
    public enum Outcome { MISSED, ANSWERED, DECLINED, UNKNOWN }
    public static final long WINDOW_MS = 15 * 60_000L;
    public static final long SHORT_MS = 10_000;
    private final long window;
    private long lastTime;
    static final int MAX_CALLERS = 128;
    private final LinkedHashMap<String, History> history;
    private final Map<Long, Attempt> active = new HashMap<>();

    // The rolling count determines when a VIP first qualifies. Once used, the
    // Meeting exception stays consumed until an answer or a whole window of quiet.
    static final class History {
        final ArrayDeque<Long> misses = new ArrayDeque<>();
        long lastCallAfterTrigger = -1;

        boolean meetingUsed() { return lastCallAfterTrigger >= 0; }

        long oldest() {
            if (misses.isEmpty()) return lastCallAfterTrigger;
            return meetingUsed() ? Math.min(misses.getFirst(), lastCallAfterTrigger) : misses.getFirst();
        }
    }

    private static final class Attempt {
        final String caller;
        final long start;
        final boolean eligible;
        Attempt(String caller, long start, boolean eligible) {
            this.eligible = eligible;
            this.caller = caller;
            this.start = start;
        }
    }

    public RepeatCalls() { this(WINDOW_MS); }

    public RepeatCalls(long windowMs) {
        this(windowMs, new LinkedHashMap<>());
    }

    RepeatCalls(long windowMs, LinkedHashMap<String, History> history) {
        this.history = history;
        if (windowMs <= 0) throw new IllegalArgumentException("Invalid window");
        window = windowMs;
    }

    public synchronized void expire(long now) {
        if (now < lastTime) throw new IllegalArgumentException("Time went backwards");
        lastTime = now;
        Iterator<History> rows = history.values().iterator();
        while (rows.hasNext()) {
            History row = rows.next();
            if (row.meetingUsed() && now - row.lastCallAfterTrigger >= window)
                row.lastCallAfterTrigger = -1;
            ArrayDeque<Long> times = row.misses;
            while (!times.isEmpty() && now - times.peekFirst() >= window) times.removeFirst();
            if (times.isEmpty() && !row.meetingUsed()) rows.remove();
        }
    }

    /** NONE means no new playback. Pass a unique call ID and an eligible canonical caller key. */
    public synchronized Alert ringing(long id, String caller, long now) {
        return ringing(id, caller, now, Policy.STANDARD, false);
    }

    synchronized Alert ringing(long id, String caller, long now, Policy policy, boolean vip) {
        expire(now);
        if (caller == null || caller.trim().isEmpty() || active.containsKey(id)) return Alert.NONE;
        active.put(id, new Attempt(caller, now, true));
        History row = history.get(caller);
        if (row != null && row.meetingUsed()) {
            row.lastCallAfterTrigger = now;
            if (policy.mode == Policy.Mode.MEETING) return Alert.NONE;
        }
        int prior = row == null ? 0 : row.misses.size();
        Alert alert = policy.decide(prior + 1, vip);
        // Reserve the exception at the decision, before async playback or hang-up.
        // The fifth attempt necessarily has an existing row with four prior misses.
        if (policy.mode == Policy.Mode.MEETING && alert != Alert.NONE)
            row.lastCallAfterTrigger = now;
        return alert;
    }

    // An answered call clears past misses even when a schedule or filter excludes this attempt.
    synchronized boolean watchForAnswer(long id, String caller, long now) {
        expire(now);
        History row = history.get(caller);
        if (row == null || active.containsKey(id)) return false;
        active.put(id, new Attempt(caller, now, false));
        // A filtered call still breaks the quiet interval, without adding a miss.
        if (!row.meetingUsed()) return false;
        row.lastCallAfterTrigger = now;
        return true;
    }

    /** Signal once on answer or terminal disconnect. The audio owner stops playback separately. */
    public synchronized void finish(long id, Outcome result, long now) {
        expire(now);
        Attempt attempt = active.remove(id);
        if (attempt == null) return;
        String caller = attempt.caller;
        if (result == Outcome.ANSWERED || result == Outcome.DECLINED) {
            history.remove(caller);
            Iterator<Attempt> pending = active.values().iterator();
            while (pending.hasNext()) {
                if (pending.next().caller.equals(caller)) pending.remove();
            }
        } else if (attempt.eligible && result == Outcome.MISSED && now - attempt.start < window) {
            // Keep insertion order equal to the order of the latest confirmed misses.
            History row = history.remove(caller);
            if (row == null) row = new History();
            if (history.size() >= MAX_CALLERS) {
                // Keep a consumed Meeting exception ahead of ordinary caller counts.
                String victim = null;
                for (Map.Entry<String, History> entry : history.entrySet()) {
                    if (!entry.getValue().meetingUsed()) { victim = entry.getKey(); break; }
                }
                if (victim == null) return;
                history.remove(victim);
            }
            history.put(caller, row);
            ArrayDeque<Long> times = row.misses;
            // Overlapping calls can disconnect in a different order than they started.
            ArrayDeque<Long> later = new ArrayDeque<>();
            while (!times.isEmpty() && times.peekLast() > attempt.start)
                later.addFirst(times.removeLast());
            times.addLast(attempt.start);
            times.addAll(later);
            if (times.size() > Policy.MAX_MISSES) times.removeFirst();
        }
    }

    public synchronized void clear() {
        history.clear();
        active.clear();
    }
}
