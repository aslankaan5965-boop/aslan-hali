package com.aslanhali.app;

import android.telecom.Call;
import android.content.SharedPreferences;
import android.content.Context;
import android.net.Uri;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

public class CallScreeningService extends android.telecom.CallScreeningService {

    private static final String CHANNEL_ID = "aslan_incoming_calls";

    private WindowManager windowManager;
    private View callerCard;
    private WindowManager.LayoutParams cardParams;

    private int startX;
    private int startY;
    private float touchX;
    private float touchY;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onScreenCall(Call.Details details) {

        String phone = "";

        try {
            Uri handle = details.getHandle();

            if (handle != null) {
                phone = handle.getSchemeSpecificPart();
            }

            saveCallHistory(phone);

            JSONObject customer = findCustomer(phone);

            if (Build.VERSION.SDK_INT >= 23 &&
                Settings.canDrawOverlays(this)) {

                showCallerCard(phone, customer);

            } else {
                showCallerNotification(phone, customer);
            }

        } catch (Exception e) {
            android.util.Log.e(
                "AslanHali",
                "Incoming call error",
                e
            );
        }

        CallResponse response = new CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build();

        respondToCall(details, response);
    }

    private void saveCallHistory(String phone) {

        try {
            SharedPreferences prefs = getSharedPreferences(
                "AslanCallHistory",
                Context.MODE_PRIVATE
            );

            JSONArray calls = new JSONArray(
                prefs.getString("calls", "[]")
            );

            JSONObject call = new JSONObject();

            call.put("phone", phone);
            call.put("direction", "incoming");
            call.put("time", System.currentTimeMillis());

            calls.put(call);

            JSONArray recent = new JSONArray();

            int start = Math.max(0, calls.length() - 200);

            for (int i = start; i < calls.length(); i++) {
                recent.put(calls.get(i));
            }

            prefs.edit()
                .putString("calls", recent.toString())
                .apply();

        } catch (Exception e) {
            android.util.Log.e(
                "AslanHali",
                "Call history error",
                e
            );
        }
    }

    private JSONObject findCustomer(String incomingPhone) {

        try {
            SharedPreferences prefs = getSharedPreferences(
                "AslanCallerId",
                Context.MODE_PRIVATE
            );

            JSONArray customers = new JSONArray(
                prefs.getString("customers", "[]")
            );

            String incomingKey = phoneKey(incomingPhone);

            if (incomingKey.isEmpty()) {
                return null;
            }

            for (int i = 0; i < customers.length(); i++) {

                JSONObject customer = customers.optJSONObject(i);

                if (customer == null) {
                    continue;
                }

                String savedKey = phoneKey(
                    customer.optString("phone", "")
                );

                if (!savedKey.isEmpty() &&
                    savedKey.equals(incomingKey)) {

                    return customer;
                }
            }

        } catch (Exception e) {
            android.util.Log.e(
                "AslanHali",
                "Customer lookup error",
                e
            );
        }

        return null;
    }

    private String phoneKey(String value) {

        if (value == null) {
            return "";
        }

        String digits = value.replaceAll("[^0-9]", "");

        if (digits.length() > 10) {
            digits = digits.substring(digits.length() - 10);
        }

        return digits;
    }

    private GradientDrawable background(
        int color,
        int radius,
        int strokeColor
    ) {

        GradientDrawable drawable = new GradientDrawable();

        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));

        if (strokeColor != 0) {
            drawable.setStroke(dp(2), strokeColor);
        }

        return drawable;
    }

    private TextView makeText(
        String value,
        int size,
        int color,
        boolean bold
    ) {

        TextView text = new TextView(this);

        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.CENTER_VERTICAL);

        if (bold) {
            text.setTypeface(null, Typeface.BOLD);
        }

        return text;
    }

    private void showCallerCard(
        String phone,
        JSONObject customer
    ) {

        try {

            if (windowManager == null) {
                windowManager = (WindowManager)
                    getSystemService(WINDOW_SERVICE);
            }

            if (callerCard != null) {
                try {
                    windowManager.removeView(callerCard);
                } catch (Exception ignored) {
                }
                callerCard = null;
            }

            boolean registered = customer != null;

            String name = registered
                ? customer.optString("name", "Kayıtlı Müşteri")
                : "YENİ MÜŞTERİ";

            String customerPhone = registered
                ? customer.optString("phone", phone)
                : phone;

            String address = registered
                ? customer.optString("addr", "")
                : "Bu numara sistemde kayıtlı değil.";

            String note = registered
                ? customer.optString("note", "")
                : "";

            LinearLayout main = new LinearLayout(this);

            main.setOrientation(LinearLayout.VERTICAL);
            main.setPadding(dp(16), dp(12), dp(16), dp(14));

            main.setBackground(background(
                Color.rgb(20, 20, 20),
                18,
                Color.rgb(190, 150, 65)
            ));

            // Üst başlık ve kapatma düğmesi
            LinearLayout header = new LinearLayout(this);

            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setOrientation(LinearLayout.HORIZONTAL);

            TextView logo = makeText(
                "ASLAN HALI",
                16,
                Color.rgb(218, 180, 95),
                true
            );

            header.addView(
                logo,
                new LinearLayout.LayoutParams(
                    0,
                    dp(42),
                    1
                )
            );

            TextView close = makeText(
                "✕",
                24,
                Color.WHITE,
                true
            );

            close.setGravity(Gravity.CENTER);

            header.addView(
                close,
                new LinearLayout.LayoutParams(
                    dp(44),
                    dp(42)
                )
            );

            close.setOnClickListener(v -> removeCallerCard());

            main.addView(header);

            // Müşteri adı
            TextView title = makeText(
                name,
                23,
                Color.WHITE,
                true
            );

            title.setPadding(0, dp(10), 0, dp(8));

            main.addView(title);

            // Kayıt durumu
            TextView status = makeText(
                registered
                    ? "KAYITLI MÜŞTERİ"
                    : "BU NUMARA KAYITLI DEĞİL",
                12,
                registered
                    ? Color.rgb(100, 210, 130)
                    : Color.rgb(255, 190, 80),
                true
            );

            main.addView(status);

            addDivider(main);

            addInfo(main, "Telefon", customerPhone);
            addInfo(main, "Adres", address);

            if (!note.trim().isEmpty()) {
                addInfo(main, "Not", note);
            }

            // Alt bilgi: kartı sürükleme alanı
            TextView dragInfo = makeText(
                "↕ Kartı buradan tutup taşıyabilirsin",
                12,
                Color.LTGRAY,
                false
            );

            dragInfo.setGravity(Gravity.CENTER);
            dragInfo.setPadding(0, dp(12), 0, 0);

            main.addView(dragInfo);

            dragInfo.setOnTouchListener(
                (view, event) -> {

                    switch (event.getAction()) {

                        case MotionEvent.ACTION_DOWN:

                            startX = cardParams.x;
                            startY = cardParams.y;

                            touchX = event.getRawX();
                            touchY = event.getRawY();

                            return true;

                        case MotionEvent.ACTION_MOVE:

                            cardParams.x = startX +
                                (int) (event.getRawX() - touchX);

                            cardParams.y = startY +
                                (int) (event.getRawY() - touchY);

                            try {
                                windowManager.updateViewLayout(
                                    callerCard,
                                    cardParams
                                );
                            } catch (Exception ignored) {
                            }

                            return true;

                        case MotionEvent.ACTION_UP:

                            saveCardPosition();

                            return true;
                    }

                    return false;
                }
            );

            SharedPreferences positionPrefs = getSharedPreferences(
                "AslanCallerCard",
                MODE_PRIVATE
            );

            int savedX = positionPrefs.getInt("x", 0);
            int savedY = positionPrefs.getInt("y", dp(70));

            int type;

            if (Build.VERSION.SDK_INT >= 26) {
                type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
            } else {
                type = WindowManager.LayoutParams.TYPE_PHONE;
            }

            cardParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            );

            cardParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;

            cardParams.x = savedX;
            cardParams.y = savedY;

            cardParams.width =
                getResources().getDisplayMetrics().widthPixels - dp(24);

            callerCard = main;

            windowManager.addView(callerCard, cardParams);

        } catch (Exception e) {

            android.util.Log.e(
                "AslanHali",
                "Caller card display error",
                e
            );

            showCallerNotification(phone, customer);
        }
    }

    private void addDivider(LinearLayout parent) {

        View line = new View(this);

        line.setBackgroundColor(Color.rgb(130, 100, 45));

        LinearLayout.LayoutParams params =
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            );

        params.setMargins(0, dp(10), 0, dp(10));

        parent.addView(line, params);
    }

    private void addInfo(
        LinearLayout parent,
        String label,
        String value
    ) {

        TextView text = makeText(
            label + ": " + value,
            15,
            Color.WHITE,
            false
        );

        text.setPadding(0, dp(5), 0, dp(5));

        parent.addView(text);
    }

    private void saveCardPosition() {

        if (cardParams == null) {
            return;
        }

        getSharedPreferences(
            "AslanCallerCard",
            Context.MODE_PRIVATE
        ).edit()
            .putInt("x", cardParams.x)
            .putInt("y", cardParams.y)
            .apply();
    }

    private void removeCallerCard() {

        try {

            if (callerCard != null && windowManager != null) {

                windowManager.removeView(callerCard);

                callerCard = null;
            }

        } catch (Exception e) {

            android.util.Log.e(
                "AslanHali",
                "Card close error",
                e
            );
        }
    }

    private void showCallerNotification(
        String phone,
        JSONObject customer
    ) {

        if (Build.VERSION.SDK_INT >= 26) {

            NotificationChannel channel =
                new NotificationChannel(
                    CHANNEL_ID,
                    "Gelen Aramalar",
                    NotificationManager.IMPORTANCE_HIGH
                );

            NotificationManager manager =
                getSystemService(NotificationManager.class);

            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }

        boolean registered = customer != null;

        String title = registered
            ? customer.optString("name", "Kayıtlı Müşteri")
            : "Yeni Müşteri";

        String message = "Telefon: " + phone;

        if (registered) {

            String address = customer.optString("addr", "");
            String note = customer.optString("note", "");

            if (!address.isEmpty()) {
                message += "\nAdres: " + address;
            }

            if (!note.isEmpty()) {
                message += "\nNot: " + note;
            }

        } else {

            message += "\nBu numara sistemde kayıtlı değil.";
        }

        NotificationCompat.Builder builder =
            new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(getApplicationInfo().icon)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(
                    new NotificationCompat.BigTextStyle()
                        .bigText(message)
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(true)
                .setAutoCancel(false);

        NotificationManager manager =
            (NotificationManager) getSystemService(
                Context.NOTIFICATION_SERVICE
            );

        if (manager != null) {
            manager.notify(7101, builder.build());
        }
    }
}
