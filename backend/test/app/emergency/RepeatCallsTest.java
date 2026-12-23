package app.emergency;

import static app.emergency.RepeatCalls.Alert.*;
import static app.emergency.RepeatCalls.Outcome.*;

public class RepeatCallsTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static RepeatCalls.Alert thirdCallAt(long time) {
        RepeatCalls calls = new RepeatCalls();
        calls.ringing(1, "A", 0);
        calls.finish(1, MISSED, 20_000);
        calls.ringing(2, "A", 300_000);
        calls.finish(2, MISSED, 320_000);
        return calls.ringing(3, "A", time);
    }

    public static void main(String[] args) {
        check(thirdCallAt(899_999) == SHORT);
        check(thirdCallAt(900_000) == NONE);
        RepeatCalls calls = new RepeatCalls();
        check(RepeatCalls.SHORT_MS == 10000);
        RepeatCalls.Alert[] expected = {NONE, NONE, SHORT, SHORT, UNTIL_CALL_END, UNTIL_CALL_END};
        for (int i = 0; i < expected.length; i++) {
            check(calls.ringing(i, "A", i) == expected[i]);
            check(calls.ringing(i, "A", i) == NONE);
            calls.finish(i, MISSED, i);
            calls.finish(i, MISSED, i);
        }
        check(calls.ringing(7, "B", 7) == NONE);
        calls.finish(7, MISSED, 7);
        check(calls.ringing(8, "A", 8) == UNTIL_CALL_END);
        calls.finish(8, ANSWERED, 8);
        check(calls.ringing(9, "A", 9) == NONE);
        for (int i = 10; i < 16; i++) {
            check(calls.ringing(i, null, i) == NONE);
            calls.finish(i, MISSED, i);
        }
        calls = new RepeatCalls(100);
        calls.ringing(1, "A", 0);
        calls.ringing(2, "A", 20);
        calls.finish(2, MISSED, 30);
        calls.finish(1, MISSED, 40);
        check(calls.ringing(3, "A", 99) == SHORT);
        calls.finish(3, UNKNOWN, 99);
        check(calls.ringing(4, "A", 100) == NONE);
        calls.finish(4, MISSED, 101);
        check(calls.ringing(5, "A", 102) == SHORT);
        calls.finish(5, DECLINED, 103);
        check(calls.ringing(6, "A", 104) == NONE);
        System.out.println("RepeatCalls tests passed");
    }
}
