package app.emergency;

import android.Manifest;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.TelecomManager;
import android.widget.EditText;

public final class Dial extends Screen {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        section("Dial a number");
        EditText number = input(root, "Phone number", true);
        Uri data = getIntent().getData();
        if (data != null && "tel".equals(data.getScheme())) number.setText(data.getSchemeSpecificPart());
        number.setSelection(number.length());
        number.setTextSize(26);
        gap(root, 18);
        keypad(root, digit -> number.append(String.valueOf(digit)));
        pair(root, "Delete", () -> {
            if (number.length() > 0) number.getText().delete(number.length()-1, number.length());
        }, "Call", () -> {
            if (!app.allowed(Manifest.permission.CALL_PHONE)) {
                requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, 6);
                return;
            }
            String raw = number.getText().toString().trim();
            if (raw.isEmpty()) return;
            try {
                getSystemService(TelecomManager.class).placeCall(Uri.fromParts("tel", raw, null), new Bundle());
            } catch (RuntimeException e) { app.toast("Unable to place call. Check phone permissions."); }
        });
        gap(root, 12);
        button(root, "Close", WHITE, this::finish);
    }
}
