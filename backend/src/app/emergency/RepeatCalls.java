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
    private final LinkedHashMap<String, ArrayDeque<Long>> history;
    private final Map<Long, Attempt> active = new HashMap<>();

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

    RepeatCalls(long windowMs, LinkedHashMap<String, ArrayDeque<Long>> history) {
        this.history = history;
        if (windowMs <= 0) throw new IllegalArgumentException("Invalid window");
        window = windowMs;
    }

    public synchronized void expire(long now) {
        if (now < lastTime) throw new IllegalArgumentException("Time went backwards");
        lastTime = now;
        Iterator<ArrayDeque<Long>> rows = history.values().iterator();
        while (rows.hasNext()) {
            ArrayDeque<Long> times = rows.next();
            while (!times.isEmpty() && now - times.peekFirst() >= window) times.removeFirst();
            if (times.isEmpty()) rows.remove();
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
        ArrayDeque<Long> times = history.get(caller);
        int prior = times == null ? 0 : times.size();
        return policy.decide(prior + 1, vip);
    }

    // An answered call clears past misses even when a schedule or filter excludes this attempt.
    synchronized void watchForAnswer(long id, String caller, long now) {
        expire(now);
        if (history.containsKey(caller)) active.putIfAbsent(id, new Attempt(caller, now, false));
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
            ArrayDeque<Long> times = history.remove(caller);
            if (times == null) times = new ArrayDeque<>();
            if (history.size() >= MAX_CALLERS) history.remove(history.keySet().iterator().next());
            history.put(caller, times);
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
