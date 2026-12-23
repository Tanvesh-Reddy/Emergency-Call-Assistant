package app.emergency;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.time.LocalDate;
import java.util.function.Consumer;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** Open once on a dedicated HandlerThread, then issue all calls and close on that thread. */
public final class AndroidCallHistory implements AutoCloseable {
    private static final String ALIAS = "repeat-caller-id-v1";
    private final Context app;
    private final DailyCalls calls;
    private final Looper owner;
    private final BroadcastReceiver receiver;
    private boolean closed;
    private final Handler timer;
    private final Runnable sweep;

    public AndroidCallHistory(Context context, SecretKey key, boolean bridge, Consumer<IOException> onCleanupFailure)
            throws IOException, GeneralSecurityException, Settings.SettingNotFoundException {
        owner = Looper.myLooper();
        if (owner == null || owner == Looper.getMainLooper()) throw new IllegalStateException("Worker required");
        app = context.getApplicationContext();
        int boot = Settings.Global.getInt(app.getContentResolver(), Settings.Global.BOOT_COUNT);
        calls = new DailyCalls(app.getNoBackupFilesDir().toPath(), key, boot,
                LocalDate.now(), SystemClock.elapsedRealtime(), RepeatCalls.WINDOW_MS, bridge);
        timer = new Handler(owner);
        sweep = () -> {
            if (closed) return;
            try {
                calls.cleanup(LocalDate.now(), SystemClock.elapsedRealtime());
                scheduleExpiry();
            } catch (IOException failure) {
                onCleanupFailure.accept(failure);
            }
        };
        scheduleExpiry();
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                sweep.run();
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        app.registerReceiver(receiver, filter, null, new Handler(owner));
    }

    // A single delayed callback while history exists. No wake lock, polling or exact alarm.
    private void scheduleExpiry() {
        timer.removeCallbacks(sweep);
        long next = calls.nextExpiry();
        if (next != Long.MAX_VALUE) timer.postDelayed(sweep, Math.max(1, next - SystemClock.elapsedRealtime()));
    }

    public RepeatCalls.Alert ringing(long id, String canonicalNumber, Policy policy, boolean vip) throws IOException {
        checkOwner();
        return calls.ringing(id, canonicalNumber, LocalDate.now(), SystemClock.elapsedRealtime(), policy, vip);
    }

    void watchForAnswer(long id, String number) throws IOException {
        checkOwner();
        calls.watchForAnswer(id, number, LocalDate.now(), SystemClock.elapsedRealtime());
    }

    public void finish(long id, RepeatCalls.Outcome outcome) throws IOException {
        checkOwner();
        calls.finish(id, outcome, LocalDate.now(), SystemClock.elapsedRealtime());
        scheduleExpiry();
    }

    public void clear() throws IOException {
        checkOwner();
        calls.clear();
        scheduleExpiry();
    }

    private void checkOwner() {
        if (closed || Looper.myLooper() != owner) throw new IllegalStateException("Inactive or wrong thread");
    }

    @Override public void close() {
        checkOwner();
        closed = true;
        timer.removeCallbacks(sweep);
        app.unregisterReceiver(receiver);
    }

    void checkpoint() throws IOException {
        checkOwner();
        calls.cleanup(LocalDate.now(), SystemClock.elapsedRealtime());
        scheduleExpiry();
    }

    static SecretKey deviceKey(boolean canCreate) throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        if (!canCreate) throw new GeneralSecurityException("Key for existing caller rules unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
                "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(256).build());
        return generator.generateKey();
    }
}
