package app.emergency;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Displays the saved switch, never claims a running process or a successful sound check. */
public final class ProtectionWidget extends AppWidgetProvider {
    static final String CONTROL = "app.emergency.WIDGET_CONTROL";
    static final String CHECK = "app.emergency.WIDGET_CHECK";

    static int page(Intent intent) {
        if (CONTROL.equals(intent.getAction())) return 5;
        if (CHECK.equals(intent.getAction())) return 6;
        return 0;
    }

    private static PendingIntent open(Context context, String action) {
        Intent intent = new Intent(context, Main.class).setAction(action);
        return PendingIntent.getActivity(context,0,intent,PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        sync((Assistant) context.getApplicationContext());
    }

    private static int widgetBackground(Palette palette) {
        switch (palette) {
            case FOREST: return R.drawable.widget_forest;
            case SUNSET: return R.drawable.widget_sunset;
            case BLOSSOM: return R.drawable.widget_blossom;
            case OCEAN: return R.drawable.widget_ocean;
            case GRAPHITE: return R.drawable.widget_graphite;
            default: return R.drawable.widget_card;
        }
    }

    static void sync(Assistant app) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            if (manager == null) return;
            int[] ids = manager.getAppWidgetIds(new ComponentName(app,ProtectionWidget.class));
            if (ids.length == 0) return;
            RemoteViews views = new RemoteViews(app.getPackageName(),R.layout.protection_widget);
            Palette selected = Palette.chosen(app.prefs);
            views.setInt(R.id.widget_frame,"setBackgroundResource",widgetBackground(selected));
            views.setInt(R.id.widget_check,"setColorFilter",selected.glow);
            views.setTextColor(R.id.widget_manage,selected.glow);
            views.setTextViewText(R.id.widget_status,app.text(app.enabled() ?
                    R.string.widget_on : R.string.widget_off));
            views.setTextViewText(R.id.widget_manage,app.text(R.string.widget_manage));
            views.setContentDescription(R.id.widget_check,app.text(R.string.bedtime));
            views.setOnClickPendingIntent(R.id.service_control,open(app,CONTROL));
            views.setOnClickPendingIntent(R.id.widget_check,open(app,CHECK));
            manager.updateAppWidget(ids,views);
        } catch (RuntimeException unavailable) {
            // An unavailable launcher must never interrupt call handling.
        }
    }
}
