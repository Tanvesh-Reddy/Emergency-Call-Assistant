package app.emergency;

/** Pure admission and alert rules. Times are minutes since local midnight. */
public final class Policy {
    public enum Mode { ALWAYS, SLEEP, STUDY, MEETING }
    public static final int MAX_MISSES = 9;
    static final Policy STANDARD = new Policy(Mode.ALWAYS, 3, 5, 1320, 420, true);
    final Mode mode;
    final int brief, full, start, end;
    final boolean unsaved;

    public Policy(Mode mode, int brief, int full, int start, int end, boolean unsaved) {
        if (brief < 2 || brief >= full || full > 8 || start < 0 || end < 0
                || start >= 1440 || end >= 1440 || start == end || mode == null)
            throw new IllegalArgumentException("Invalid protection rules");
        this.mode = mode;
        this.brief = brief;
        this.full = full;
        this.start = start;
        this.end = end;
        this.unsaved = unsaved;
    }

    boolean active(int minute) {
        if (mode != Mode.SLEEP) return true;
        return start < end ? minute >= start && minute < end : minute >= start || minute < end;
    }

    boolean vipOnly() {
        return mode == Mode.STUDY || mode == Mode.MEETING;
    }

    boolean admits(int minute, boolean vip, boolean saved, boolean spamOrBlocked) {
        return active(minute) && !spamOrBlocked && (vip || (!vipOnly() && (unsaved || saved)));
    }

    RepeatCalls.Alert decide(int attempt, boolean vip) {
        // Meeting has one exception, independent of user and per-caller thresholds.
        if (mode == Mode.MEETING)
            return vip && attempt == 5 ? RepeatCalls.Alert.UNTIL_CALL_END : RepeatCalls.Alert.NONE;
        if (vip || attempt >= full) return RepeatCalls.Alert.UNTIL_CALL_END;
        return attempt >= brief ? RepeatCalls.Alert.SHORT : RepeatCalls.Alert.NONE;
    }
}
