package app.emergency;

import static app.emergency.RepeatCalls.Alert.*;
import static app.emergency.Policy.Mode.*;

public class PolicyTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) {
        Policy study = new Policy(STUDY, 3, 5, 1320, 420, true);
        check(!study.admits(0, false, true, false));
        check(study.admits(0, true, false, false));
        check(!study.admits(0, true, true, true));
        Policy saved = new Policy(ALWAYS, 2, 4, 1320, 420, false);
        check(!saved.admits(800, false, false, false));
        check(saved.admits(800, false, true, false));
        check(saved.admits(800, true, false, false));
        check(!saved.admits(800, false, true, true));
        check(Policy.STANDARD.admits(800, false, false, false));
        Policy sleep = new Policy(SLEEP, 3, 5, 1320, 420, true);
        Policy day = new Policy(SLEEP, 3, 5, 600, 690, true);
        for (int i = 0; i < 1440; i++) {
            check(sleep.admits(i, true, true, false) == (i >= 1320 || i < 420));
            check(day.active(i) == (i >= 600 && i < 690));
        }
        for (Policy.Mode mode : new Policy.Mode[]{ALWAYS, MEETING, SLEEP}) {
            for (int a = 2; a <= 7; a++) for (int b = a + 1; b <= 8; b++) {
                Policy p = new Policy(mode, a, b, 1320, 420, true);
                int shift = mode == MEETING ? 2 : 0;
                RepeatCalls calls = new RepeatCalls();
                check(calls.ringing(0, "vip", 0, p, true) == UNTIL_CALL_END);
                check(calls.ringing(0, "vip", 0, p, true) == NONE);
                for (int i = 1; i <= 12; i++) {
                    check(calls.ringing(i, "caller", i, p, false) ==
                            (i >= b + shift ? UNTIL_CALL_END : i >= a + shift ? SHORT : NONE));
                    calls.finish(i, RepeatCalls.Outcome.MISSED, i);
                }
            }
        }
        try {
            new Policy(ALWAYS, 5, 5, 100, 120, false);
            throw new AssertionError("Equal thresholds accepted");
        } catch (IllegalArgumentException expected) { }
        System.out.println("Policy tests passed");
    }
}
