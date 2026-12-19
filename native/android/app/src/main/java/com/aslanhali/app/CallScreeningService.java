package com.aslanhali.app;

import android.telecom.Call;
import android.content.SharedPreferences;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

public class CallScreeningService extends android.telecom.CallScreeningService {

    private static final String CHANNEL_ID = "aslan_incoming_calls";

    private WindowManager windowManager;
    private View callerView;
    private WindowManager.LayoutParams cardParams;

    private float downX, downY;
    private int startX, startY;

    @Override
    public void onScreenCall(Call.Details details) {

        String phone = "";

        try {
            Uri handle = details.getHandle();

            if (handle != null) {
                phone = handle.getSchemeSpecificPart();
            }

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Phone error", e);
        }

        final String incomingPhone = phone;

        CallResponse response = new CallResponse.Builder()
                .setDisallowCall(false)
                .setRejectCall(false)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .build();

        respondToCall(details, response);

        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                saveCallHistory(incomingPhone);

                if (Build.VERSION.SDK_INT >= 23
                        && Settings.canDrawOverlays(this)) {

                    showCallerCard(incomingPhone);

                } else {
                    showCallerNotification(incomingPhone);
                }

            } catch (Exception e) {
                android.util.Log.e("AslanHali", "Caller error", e);
                showCallerNotification(incomingPhone);
            }
        });
    }

    private void saveCallHistory(String phone) {
        try {
            SharedPreferences p = getSharedPreferences(
                    "AslanCallHistory",
                    MODE_PRIVATE
            );

            JSONArray a = new JSONArray(
                    p.getString("calls", "[]")
            );

            JSONObject row = new JSONObject();

            row.put("phone", phone);
            row.put("direction", "incoming");
            row.put("time", System.currentTimeMillis());

            a.put(row);

            JSONArray recent = new JSONArray();

            for (int i = Math.max(0, a.length() - 200);
                 i < a.length(); i++) {
                recent.put(a.get(i));
            }

            p.edit()
                    .putString("calls", recent.toString())
                    .apply();

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "History error", e);
        }
    }

    private JSONObject findCustomer(String phone) {
        try {
            JSONArray a = new JSONArray(
                    getSharedPreferences(
                            "AslanCallerId",
                            MODE_PRIVATE
                    ).getString("customers", "[]")
            );

            String key = phoneKey(phone);

            for (int i = 0; i < a.length(); i++) {
                JSONObject c = a.optJSONObject(i);

                if (c != null &&
                        key.equals(phoneKey(c.optString("phone")))) {
                    return c;
                }
            }

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Customer error", e);
        }

        return null;
    }

    private String phoneKey(String s) {
        if (s == null) return "";

        String d = s.replaceAll("[^0-9]", "");

        return d.length() > 10
                ? d.substring(d.length() - 10)
                : d;
    }

    private int dp(float n) {
        return (int) (
                n * getResources().getDisplayMetrics().density + 0.5f
        );
    }

    private GradientDrawable shape(int color) {
        GradientDrawable d = new GradientDrawable();

        d.setColor(color);
        d.setCornerRadius(dp(16));
        d.setStroke(dp(1), 0xFF4B9BE8);

        return d;
    }

    private TextView text(String s, int size, boolean bold) {
        TextView t = new TextView(this);

        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(size);

        if (bold) {
            t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        t.setPadding(dp(5), dp(4), dp(5), dp(4));

        return t;
    }

    private void addLine(
            LinearLayout box,
            String s,
            int size,
            boolean bold,
            int gravity
    ) {
        TextView t = text(s, size, bold);
        t.setGravity(gravity);

        box.addView(
                t,
                new LinearLayout.LayoutParams(-1, -2)
        );
    }

    private void showCallerCard(String phone) {
        try {
            if (windowManager == null) {
                windowManager = (WindowManager)
                        getSystemService(WINDOW_SERVICE);
            }

            removeCallerCard();

            final JSONObject customer = findCustomer(phone);
            final boolean isNewCustomer = customer == null;

            final String[] customerIdHolder = {""};

            LinearLayout card = new LinearLayout(this);

            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(8), dp(12), dp(10));
            card.setBackground(shape(0xFF0C2F55));

            LinearLayout header = new LinearLayout(this);
            header.setGravity(Gravity.CENTER_VERTICAL);

            TextView brand = text(
                    "ASLAN HALI YIKAMA",
                    17,
                    true
            );

            header.addView(
                    brand,
                    new LinearLayout.LayoutParams(0, -2, 1)
            );

            TextView close = text("✕", 22, true);
            close.setGravity(Gravity.CENTER);
            close.setOnClickListener(v -> removeCallerCard());

            header.addView(
                    close,
                    new LinearLayout.LayoutParams(dp(40), dp(40))
            );

            card.addView(header);

            TextView phoneText = text(phone, 15, true);
            phoneText.setGravity(Gravity.CENTER);
            card.addView(phoneText);

            ScrollView scroll = new ScrollView(this);

            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);

            if (isNewCustomer) {

                addLine(
                        body,
                        "YENİ MÜŞTERİ",
                        18,
                        true,
                        Gravity.CENTER
                );

                addLine(
                        body,
                        "Sipariş No: Yok",
                        14,
                        false,
                        Gravity.START
                );

                addLine(
                        body,
                        "Adres: Kayıtlı değil",
                        14,
                        false,
                        Gravity.START
                );

                addLine(
                        body,
                        "Bu numara kayıtlı değil.",
                        14,
                        true,
                        Gravity.CENTER
                );

            } else {

                customerIdHolder[0] =
                        customer.optString("id", "");

                addLine(
                        body,
                        customer.optString("name", "Müşteri"),
                        18,
                        true,
                        Gravity.CENTER
                );

                String address = customer.optString("addr", "");

                addLine(
                        body,
                        "Adres: " + (
                                address.isEmpty()
                                        ? "Kayıtlı değil"
                                        : address
                        ),
                        14,
                        false,
                        Gravity.START
                );

                addLine(
                        body,
                        "Sipariş bilgileri uygulamada görüntülenebilir.",
                        14,
                        false,
                        Gravity.CENTER
                );
            }

            scroll.addView(body);

            card.addView(
                    scroll,
                    new LinearLayout.LayoutParams(-1, dp(150))
            );

            LinearLayout actions = new LinearLayout(this);
            actions.setGravity(Gravity.CENTER);

            Button action = new Button(this);

            action.setText(
                    isNewCustomer
                            ? "KAYIT OLUŞTUR"
                            : "UYGULAMAYI AÇ"
            );

            actions.addView(
                    action,
                    new LinearLayout.LayoutParams(0, dp(48), 1)
            );

            action.setOnClickListener(v -> {
                Intent intent = getPackageManager()
                        .getLaunchIntentForPackage(getPackageName());

                if (intent != null) {
                    intent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK |
                            Intent.FLAG_ACTIVITY_CLEAR_TOP |
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    );

                    intent.putExtra("caller_number", phone);
                    intent.putExtra(
                            "customer_id",
                            customerIdHolder[0]
                    );

                    intent.putExtra(
                            "aslan_action",
                            isNewCustomer
                                    ? "create_customer"
                                    : "open_customer"
                    );

                    startActivity(intent);
                }
            });

            Button message = new Button(this);
            message.setText("MESAJ");

            actions.addView(
                    message,
                    new LinearLayout.LayoutParams(0, dp(48), 1)
            );

            message.setOnClickListener(v -> {
                try {
                    Intent intent = new Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse(
                                    "https://wa.me/90" + phoneKey(phone)
                            )
                    );

                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);

                } catch (Exception e) {
                    android.util.Log.e(
                            "AslanHali",
                            "WhatsApp error",
                            e
                    );
                }
            });

            card.addView(actions);

            header.setOnTouchListener((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = e.getRawX();
                    downY = e.getRawY();

                    startX = cardParams.x;
                    startY = cardParams.y;

                    return true;
                }

                if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    cardParams.x = startX
                            + (int) (e.getRawX() - downX);

                    cardParams.y = startY
                            + (int) (e.getRawY() - downY);

                    windowManager.updateViewLayout(
                            callerView,
                            cardParams
                    );

                    return true;
                }

                return true;
            });

            callerView = card;

            int type = Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;

            cardParams = new WindowManager.LayoutParams(
                    -1,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );

            cardParams.gravity =
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL;

            cardParams.y = dp(70);

            windowManager.addView(callerView, cardParams);

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Card error", e);
            showCallerNotification(phone);
        }
    }

    private void removeCallerCard() {
        try {
            if (callerView != null && windowManager != null) {
                windowManager.removeView(callerView);
            }
        } catch (Exception ignored) {}

        callerView = null;
    }

    private void showCallerNotification(String phone) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Gelen Aramalar",
                    NotificationManager.IMPORTANCE_HIGH
            );

            NotificationManager manager =
                    (NotificationManager) getSystemService(
                            NOTIFICATION_SERVICE
                    );

            manager.createNotificationChannel(channel);
        }

        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(this, CHANNEL_ID)
                        .setSmallIcon(getApplicationInfo().icon)
                        .setContentTitle("ASLAN HALI YIKAMA")
                        .setContentText("Arayan: " + phone)
                        .setPriority(NotificationCompat.PRIORITY_MAX)
                        .setCategory(NotificationCompat.CATEGORY_CALL)
                        .setDefaults(Notification.DEFAULT_ALL)
                        .setAutoCancel(true);

        NotificationManager manager =
                (NotificationManager) getSystemService(
                        NOTIFICATION_SERVICE
                );

        manager.notify(7101, builder.build());
    }
}
