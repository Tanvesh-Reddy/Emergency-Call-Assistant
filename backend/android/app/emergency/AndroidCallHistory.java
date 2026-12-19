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

    public AndroidCallHistory(Context context, Consumer<IOException> onCleanupFailure)
            throws IOException, GeneralSecurityException, Settings.SettingNotFoundException {
        owner = Looper.myLooper();
        if (owner == null || owner == Looper.getMainLooper()) throw new IllegalStateException("Worker required");
        app = context.getApplicationContext();
        int boot = Settings.Global.getInt(app.getContentResolver(), Settings.Global.BOOT_COUNT);
        calls = new DailyCalls(app.getNoBackupFilesDir().toPath(), deviceKey(), boot,
                LocalDate.now(), SystemClock.elapsedRealtime(), RepeatCalls.WINDOW_MS);
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (closed) return;
                try {
                    calls.cleanup(LocalDate.now(), SystemClock.elapsedRealtime());
                } catch (IOException failure) {
                    onCleanupFailure.accept(failure);
                }
            }
        };
        IntentFilter filter = new IntentFilter(Intent.ACTION_DATE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        app.registerReceiver(receiver, filter, null, new Handler(owner));
    }

    public RepeatCalls.Alert ringing(long id, String canonicalNumber) throws IOException {
        checkOwner();
        return calls.ringing(id, canonicalNumber, LocalDate.now(), SystemClock.elapsedRealtime());
    }

    public void finish(long id, RepeatCalls.Outcome outcome) throws IOException {
        checkOwner();
        calls.finish(id, outcome, LocalDate.now(), SystemClock.elapsedRealtime());
    }

    public void clear() throws IOException {
        checkOwner();
        calls.clear();
    }

    private void checkOwner() {
        if (closed || Looper.myLooper() != owner) throw new IllegalStateException("Inactive or wrong thread");
    }

    @Override public void close() {
        checkOwner();
        closed = true;
        app.unregisterReceiver(receiver);
    }

    private static SecretKey deviceKey() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
                "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(256).build());
        return generator.generateKey();
    }
}
