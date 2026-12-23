package app.emergency;

import static app.emergency.RepeatCalls.Alert.*;
import static app.emergency.Policy.Mode.*;

public class PolicyTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void meetingSequence() {
        Policy meeting = new Policy(MEETING, 3, 5, 0, 1, true);
        RepeatCalls calls = new RepeatCalls();
        long time = 0;
        for (int n=1; n<=14; n++) {
            check(calls.ringing(n,"one",time,meeting,true) == (n == 5 ? UNTIL_CALL_END : NONE));
            calls.finish(n,RepeatCalls.Outcome.MISSED,time+20_000);
            if (n < 14) time += 185_000;
        }
        // One second short of a full quiet interval must not start a new series.
        time += RepeatCalls.WINDOW_MS-1000;
        for (int n=1; n<=5; n++) {
            check(calls.ringing(n,"one",time,meeting,true) == NONE);
            calls.finish(n,RepeatCalls.Outcome.MISSED,time);
        }
        time += RepeatCalls.WINDOW_MS;
        for (int n=1; n<=5; n++) {
            check(calls.ringing(n,"one",time,meeting,true) == (n == 5 ? UNTIL_CALL_END : NONE));
            calls.finish(n,RepeatCalls.Outcome.MISSED,time);
        }
        // Other modes retain their existing VIP rules. Returning to Meeting
        // must not unlock another alert for the same unanswered sequence.
        check(calls.ringing(6,"one",time,Policy.STANDARD,true) == UNTIL_CALL_END);
        calls.finish(6,RepeatCalls.Outcome.MISSED,time);
        check(calls.ringing(7,"one",time,meeting,true) == NONE);
        calls.finish(7,RepeatCalls.Outcome.ANSWERED,time);
        for (int n=1; n<=5; n++) {
            check(calls.ringing(n,"one",time,meeting,true) == (n == 5 ? UNTIL_CALL_END : NONE));
            calls.finish(n,RepeatCalls.Outcome.MISSED,time);
        }
    }

    public static void main(String[] args) {
        meetingSequence();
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
                if (mode == MEETING) {
                    check(!p.admits(0,false,true,false));
                    check(!p.admits(0,false,false,false));
                    check(p.admits(0,true,false,false));
                    check(!p.admits(0,true,true,true));
                    RepeatCalls series = new RepeatCalls();
                    for (int n = 1; n <= 12; n++) {
                        check(p.decide(n,false) == NONE);
                        check(series.ringing(n,"vip",n,p,true) == (n == 5 ? UNTIL_CALL_END : NONE));
                        series.finish(n,RepeatCalls.Outcome.MISSED,n);
                    }
                    continue;
                }
                RepeatCalls calls = new RepeatCalls();
                check(calls.ringing(0, "vip", 0, p, true) == UNTIL_CALL_END);
                check(calls.ringing(0, "vip", 0, p, true) == NONE);
                for (int i = 1; i <= 12; i++) {
                    check(calls.ringing(i, "caller", i, p, false) ==
                            (i >= b ? UNTIL_CALL_END : i >= a ? SHORT : NONE));
                    calls.finish(i, RepeatCalls.Outcome.MISSED, i);
                }
            }
        }
        Policy meeting = new Policy(MEETING, 2, 3, 0, 1, false);
        RepeatCalls window = new RepeatCalls();
        for (int n = 0; n < 4; n++) {
            check(window.ringing(n,"a",n,meeting,true) == NONE);
            window.finish(n,RepeatCalls.Outcome.MISSED,n);
        }
        check(window.ringing(4,"b",4,meeting,true) == NONE);
        check(window.ringing(5,"a",RepeatCalls.WINDOW_MS,meeting,true) == NONE);
        window.finish(5,RepeatCalls.Outcome.ANSWERED,RepeatCalls.WINDOW_MS);
        check(window.ringing(6,"a",RepeatCalls.WINDOW_MS,meeting,true) == NONE);
        try {
            new Policy(ALWAYS, 5, 5, 100, 120, false);
            throw new AssertionError("Equal thresholds accepted");
        } catch (IllegalArgumentException expected) { }
        System.out.println("Policy tests passed");
    }
}
