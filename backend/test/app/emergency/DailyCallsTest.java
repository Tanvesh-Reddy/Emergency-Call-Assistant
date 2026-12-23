package app.emergency;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import static app.emergency.RepeatCalls.Alert.*;
import static app.emergency.RepeatCalls.Outcome.*;

public class DailyCallsTest {
    private static final LocalDate DAY = LocalDate.of(2028, 12, 31);
    private static final LocalDate NEXT = DAY.plusDays(1);
    private static final String NUMBER = "+12025550123";
    private static final long WINDOW = 900_000;
    private static long id;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void miss(DailyCalls calls, String caller, LocalDate day, long now) throws Exception {
        calls.ringing(++id, caller, day, now);
        calls.finish(id, MISSED, day, now);
    }

    private static void meetingRestart(Path dir, SecretKey key) throws Exception {
        Policy meeting = new Policy(Policy.Mode.MEETING,3,5,1320,420,true);
        DailyCalls calls = new DailyCalls(dir,key,1,DAY,0,WINDOW,true);
        for (int i=0;i<4;i++) miss(calls,NUMBER,DAY,i*185_000L);
        check(calls.ringing(++id,NUMBER,DAY,740_000,meeting,true) == UNTIL_CALL_END);
        // Restart before the fifth call disconnects. The four misses are still
        // present, but the Meeting exception was reserved before playback.
        calls = new DailyCalls(dir,key,1,NEXT,741_000,WINDOW,true);
        check(calls.ringing(++id,NUMBER,NEXT,742_000,meeting,true) == NONE);
        calls.finish(id,MISSED,NEXT,743_000);
        calls = new DailyCalls(dir,key,1,NEXT,925_000,WINDOW,true);
        check(calls.ringing(++id,NUMBER,NEXT,925_000,meeting,true) == NONE);
        calls.finish(id,MISSED,NEXT,926_000);
        // A filtered call extends the quiet timer, without inflating the count.
        calls.watchForAnswer(++id,NUMBER,NEXT,1_800_000);
        calls.finish(id,MISSED,NEXT,1_800_001);
        calls.cleanup(NEXT,1_900_000);
        calls = new DailyCalls(dir,key,1,NEXT,1_910_000,WINDOW,true);
        check(calls.nextExpiry() == 1_800_000 + WINDOW);
        for (int i=0;i<5;i++) {
            check(calls.ringing(++id,NUMBER,NEXT,2_000_000+i,meeting,true) == NONE);
            calls.finish(id,MISSED,NEXT,2_000_000+i);
        }
        calls.cleanup(NEXT,2_000_004 + WINDOW);
        check(calls.nextExpiry() == Long.MAX_VALUE);
        check(!Files.exists(dir.resolve("repeat-calls.bin")));
    }

    public static void main(String[] args) throws Exception {
        SecretKey key = KeyGenerator.getInstance("HmacSHA256").generateKey();
        Path dir = Files.createTempDirectory("history-test");
        Path file = dir.resolve("repeat-calls.bin");
        DailyCalls calls = new DailyCalls(dir, key, 1, DAY, 0, WINDOW);
        miss(calls, NUMBER, DAY, 1);
        check(calls.nextExpiry() == 1 + WINDOW);
        miss(calls, NUMBER, DAY, 2);
        check(!new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1).contains(NUMBER));
        calls = new DailyCalls(dir, key, 1, DAY, 3, WINDOW);
        check(calls.ringing(++id, NUMBER, DAY, 4) == SHORT);
        calls.finish(id, MISSED, NEXT, 5);
        check(!Files.exists(file));
        miss(calls, NUMBER, NEXT, 6);
        check(calls.ringing(++id, NUMBER, NEXT, 7) == NONE);
        calls.finish(id, MISSED, NEXT, 8);
        calls.cleanup(NEXT, 9); // delayed broadcast must preserve today's misses
        check(calls.ringing(++id, NUMBER, NEXT, 10) == SHORT);
        calls.cleanup(NEXT.plusDays(1), 11);
        check(!Files.exists(file));

        calls = new DailyCalls(dir, key, 1, DAY, 12, WINDOW);
        miss(calls, NUMBER, DAY, 13);
        miss(calls, NUMBER, DAY, 14);
        calls = new DailyCalls(dir, key, 1, NEXT, 15, WINDOW);
        check(!Files.exists(file));
        check(calls.ringing(++id, NUMBER, NEXT, 16) == NONE);
        calls.finish(id, MISSED, NEXT, 17);
        calls = new DailyCalls(dir, key, 2, NEXT, 18, WINDOW);
        check(!Files.exists(file));
        miss(calls, NUMBER, NEXT, 19);
        calls = new DailyCalls(dir, key, 2, NEXT, 19 + WINDOW, WINDOW);
        check(!Files.exists(file));

        for (int i = 0; i <= RepeatCalls.MAX_CALLERS; i++) {
            for (int j = 0; j < Policy.MAX_MISSES + 1; j++) miss(calls, "caller" + i, NEXT, WINDOW + 20);
        }
        check(Files.size(file) == DailyCalls.MAX_BYTES);
        calls = new DailyCalls(dir, key, 2, NEXT, WINDOW + 21, WINDOW);
        check(calls.ringing(++id, "caller0", NEXT, WINDOW + 22) == NONE);
        check(calls.ringing(++id, "caller1", NEXT, WINDOW + 23) == UNTIL_CALL_END);
        byte[] damaged = Files.readAllBytes(file);
        damaged[30] ^= 1;
        Files.write(file, damaged);
        calls = new DailyCalls(dir, key, 2, NEXT, WINDOW + 24, WINDOW);
        check(!Files.exists(file));
        miss(calls, NUMBER, NEXT, WINDOW + 25);
        calls.clear();
        calls = new DailyCalls(dir, key, 2, DAY, 0, WINDOW, true);
        miss(calls, NUMBER, DAY, 1);
        check(calls.nextExpiry() == 1 + WINDOW);
        miss(calls, NUMBER, DAY, 2);
        calls.cleanup(NEXT, 10);
        check(calls.ringing(++id, NUMBER, NEXT, 11) == SHORT);
        calls.clear();
        calls = new DailyCalls(dir, key, 2, DAY, 0, WINDOW, true);
        miss(calls, NUMBER, DAY, 1);
        check(calls.nextExpiry() == 1 + WINDOW);
        miss(calls, NUMBER, DAY, 2);
        calls = new DailyCalls(dir, key, 2, NEXT, 10, WINDOW, true);
        check(calls.ringing(++id, NUMBER, NEXT, 11) == SHORT);
        check(calls.ringing(++id, NUMBER, NEXT, WINDOW + 1) == NONE);
        calls.cleanup(NEXT, WINDOW + 2);
        check(!Files.exists(file));
        meetingRestart(dir,key);
        Files.delete(dir);
        System.out.println("DailyCalls tests passed. Maximum snapshot bytes = " + DailyCalls.MAX_BYTES);
    }
}
