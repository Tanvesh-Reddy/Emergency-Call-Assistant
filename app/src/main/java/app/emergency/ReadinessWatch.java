package app.emergency;

import android.app.NotificationManager;
import android.content.*;
import android.database.ContentObserver;
import android.media.*;
import android.os.*;
import android.provider.Settings;

/** Refresh warnings only on system changes. Optional listeners must never stop call handling. */
final class ReadinessWatch {
    private final Assistant app;
    private final Runnable refresh;
    private final AudioManager audio;
    private boolean listening, devices, settings;
    private int volume;

    ReadinessWatch(Assistant app, Runnable refresh) {
        this.app = app;
        this.refresh = refresh;
        audio = app.getSystemService(AudioManager.class);
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
    }

    private void schedule() {
        app.ui.removeCallbacks(refresh);
        app.ui.postDelayed(refresh,350);
    }
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { schedule(); }
    };
    private final AudioDeviceCallback outputs = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) { schedule(); }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) { schedule(); }
    };
    private ContentObserver observer;

    void start() {
        try {
            IntentFilter filter = new IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION);
            filter.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
            filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(changes,filter,Context.RECEIVER_NOT_EXPORTED);
            else app.registerReceiver(changes,filter);
            listening = true;
        } catch (RuntimeException unavailable) { /* Recheck on resume. */ }
        try {
            audio.registerAudioDeviceCallback(outputs,app.ui);
            devices = true;
        } catch (RuntimeException unavailable) { /* Some devices omit route callbacks. */ }
        try {
            // Android has no public media-volume broadcast. Read only the stream volume.
            observer = new ContentObserver(app.ui) {
                @Override public void onChange(boolean selfChange) {
                    int now = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                    if (volume != now) { volume = now; schedule(); }
                }
            };
            app.getContentResolver().registerContentObserver(Settings.System.CONTENT_URI,true,observer);
            settings = true;
        } catch (RuntimeException unavailable) { /* Also check before each alert. */ }
    }

    void close() {
        if (settings) app.getContentResolver().unregisterContentObserver(observer);
        if (devices) audio.unregisterAudioDeviceCallback(outputs);
        if (listening) app.unregisterReceiver(changes);
        app.ui.removeCallbacks(refresh);
    }
}
