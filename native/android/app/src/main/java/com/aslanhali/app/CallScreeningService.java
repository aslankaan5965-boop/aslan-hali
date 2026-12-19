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
import android.app.PendingIntent;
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
            if (handle != null) phone = handle.getSchemeSpecificPart();
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Incoming number read error", e);
        }

        // Android'a aramayi bekletmeden bildir; ekran kartini ana UI thread'inde ac.
        try {
            CallResponse response = new CallResponse.Builder()
                .setDisallowCall(false)
                .setRejectCall(false)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .build();
            respondToCall(details, response);
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Call response error", e);
        }

        final String incomingPhone = phone;

        boolean queued = new Handler(Looper.getMainLooper()).post(() -> {
            try {
                saveCallHistory(incomingPhone);

                if (Build.VERSION.SDK_INT >= 23 && Settings.canDrawOverlays(this)) {
                    showCallerCard(incomingPhone);
                } else {
                    showCallerNotification(incomingPhone);
                }
            } catch (Exception e) {
                android.util.Log.e("AslanHali", "Incoming call UI error", e);
                showCallerNotification(incomingPhone);
            }
        });

        // Ana thread gorevi kuyruga alinmazsa bildirim yedegini yine goster.
        if (!queued) {
            try {
                showCallerNotification(incomingPhone);
            } catch (Exception e) {
                android.util.Log.e("AslanHali", "Incoming call fallback error", e);
            }
        }
    }

    private void saveCallHistory(String phone) {
        try {
            SharedPreferences p = getSharedPreferences("AslanCallHistory", MODE_PRIVATE);
            JSONArray a = new JSONArray(p.getString("calls", "[]"));

            JSONObject row = new JSONObject();
            row.put("phone", phone);
            row.put("direction", "incoming");
            row.put("time", System.currentTimeMillis());
            a.put(row);

            JSONArray recent = new JSONArray();
            for (int i = Math.max(0, a.length() - 200); i < a.length(); i++) {
                recent.put(a.get(i));
            }

            p.edit().putString("calls", recent.toString()).apply();
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Call history save error", e);
        }
    }

    private JSONObject findCustomer(String phone) {
        try {
            JSONArray a = new JSONArray(
                getSharedPreferences("AslanCallerId", MODE_PRIVATE)
                    .getString("customers", "[]")
            );

            String key = phoneKey(phone);

            for (int i = 0; i < a.length(); i++) {
                JSONObject c = a.optJSONObject(i);

                if (c != null && key.equals(phoneKey(c.optString("phone")))) {
                    return c;
                }
            }
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Customer lookup error", e);
        }

        return null;
    }

    private String phoneKey(String s) {
        if (s == null) return "";

        String d = s.replaceAll("[^0-9]", "");

        return d.length() > 10 ? d.substring(d.length() - 10) : d;
    }

    private JSONObject latestOpenOrder(JSONObject customer) {
        try {
            JSONArray a = new JSONArray(
                getSharedPreferences("AslanCallerId", MODE_PRIVATE)
                    .getString("orders", "[]")
            );

            JSONObject best = null;
            int bestNo = -1;
            String cid = customer.optString("id", "");

            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;

                String status = o.optString("status", "");

                if (!(status.equals("yikamada")
                    || status.equals("dagitim")
                    || status.equals("hazir")
                    || status.equals("beklemede"))) {
                    continue;
                }

                if (!cid.isEmpty() && !cid.equals(o.optString("cid", ""))) {
                    continue;
                }

                int no = o.optInt("no", 0);

                if (best == null || no > bestNo) {
                    best = o;
                    bestNo = no;
                }
            }

            return best;
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Order lookup error", e);
            return null;
        }
    }

    private double orderTotal(JSONObject o) {
        double total = 0;

        JSONArray items = o.optJSONArray("items");
        if (items == null) return 0;

        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;

            double price = it.optDouble("price", 0);

            total += price * (
                it.optString("unit").equals("m2")
                    ? it.optDouble("area", 0)
                    : it.optDouble("count", 1)
            );
        }

        JSONArray opts = o.optJSONArray("opts");

        // Add-on and discount calculation is intentionally not guessed; the displayed order total uses item totals.
        return total;
    }

    private double customerDebt(JSONObject customer) {
        double debt = 0;

        try {
            JSONArray a = new JSONArray(
                getSharedPreferences("AslanCallerId", MODE_PRIVATE)
                    .getString("orders", "[]")
            );

            String cid = customer.optString("id", "");

            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;

                if (!cid.isEmpty() && !cid.equals(o.optString("cid", ""))) {
                    continue;
                }

                if (!o.optString("status").equals("borc")) continue;

                double total = orderTotal(o);
                JSONArray pays = o.optJSONArray("payments");

                if (pays != null) {
                    for (int j = 0; j < pays.length(); j++) {
                        total -= pays.optJSONObject(j) == null
                            ? 0
                            : pays.optJSONObject(j).optDouble("amt", 0);
                    }
                }

                debt += Math.max(0, total);
            }
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Debt calculation error", e);
        }

        return debt;
    }

    private String money(double n) {
        return String.format(
            java.util.Locale.forLanguageTag("tr-TR"),
            "%,.0f TL",
            n
        );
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

    private void showCallerCard(String phone) {
        try {
            if (windowManager == null) {
                windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            }

            removeCallerCard();

            JSONObject customer = findCustomer(phone);
            JSONObject order = customer == null
                ? null
                : latestOpenOrder(customer);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(12), dp(8), dp(12), dp(10));
            card.setBackground(shape(0xFF0C2F55));

            LinearLayout header = new LinearLayout(this);
            header.setGravity(Gravity.CENTER_VERTICAL);

            TextView brand = text("ASLAN HALI YIKAMA", 17, true);
            brand.setTextColor(0xFFFFFFFF);

            header.addView(
                brand,
                new LinearLayout.LayoutParams(0, -2, 1)
            );

            TextView close = text("✕", 22, true);
            close.setGravity(Gravity.CENTER);
            close.setOnClickListener(v -> removeCallerCard());

            header.addView(close, new LinearLayout.LayoutParams(dp(40), dp(40)));
            card.addView(header);

            TextView phoneText = text(phone, 15, true);
            phoneText.setGravity(Gravity.CENTER);
            card.addView(phoneText);

            ScrollView scroll = new ScrollView(this);

            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(2), dp(5), dp(2), dp(5));

            String customerId = "";
            String orderId = "";

            if (customer == null) {
                addLine(body, "YENİ MÜŞTERİ", 18, true, Gravity.CENTER);
                addLine(body, "Sipariş No: Yok", 14, false, Gravity.START);
                addLine(body, "Adres: Kayıtlı değil.", 14, false, Gravity.START);
                addLine(body, "⚠️ Bu numara kayıtlı değil.", 14, true, Gravity.CENTER);
            } else {
                customerId = customer.optString("id", "");

                addLine(
                    body,
                    customer.optString("name", "Kayıtlı Müşteri"),
                    18,
                    true,
                    Gravity.CENTER
                );

                String addr = customer.optString("addr", "").trim();

                if (order == null) {
                    addLine(body, "Sipariş No: Açık sipariş yok", 14, false, Gravity.START);

                    addLine(
                        body,
                        "Adres: " + (addr.isEmpty() ? "Kayıtlı değil" : addr),
                        14,
                        false,
                        Gravity.START
                    );

                    addLine(
                        body,
                        "Veresiye: " + money(customerDebt(customer)),
                        14,
                        true,
                        Gravity.START
                    );
                } else {
                    orderId = order.optString("id", "");

                    addLine(
                        body,
                        "Sipariş No: " + order.optString("no", "-"),
                        14,
                        false,
                        Gravity.START
                    );

                    addLine(
                        body,
                        "Adres: " + (addr.isEmpty()
                            ? order.optString("addr", "Kayıtlı değil")
                            : addr),
                        14,
                        false,
                        Gravity.START
                    );

                    double total = orderTotal(order);

                    if (total <= 0) {
                        addLine(body, "⚠️ SİPARİŞ AÇIK", 15, true, Gravity.CENTER);
                        addLine(body, "Fiyat henüz girilmedi.", 14, false, Gravity.CENTER);
                        addLine(body, "Siparişler bölümünde.", 13, false, Gravity.CENTER);
                    } else {
                        addLine(
                            body,
                            order.optString("status").equals("yikamada")
                                ? "Yıkama Bölümünde."
                                : "Siparişler bölümünde.",
                            13,
                            false,
                            Gravity.CENTER
                        );

                        addLine(body, "SİPARİŞ BİLGİSİ", 15, true, Gravity.CENTER);

                        JSONArray items = order.optJSONArray("items");
                        int count = 0;

                        if (items != null) {
                            for (int i = 0; i < items.length(); i++) {
                                JSONObject it = items.optJSONObject(i);

                                if (it != null) {
                                    count += (int) Math.max(
                                        1,
                                        it.optDouble("count", 1)
                                    );
                                }
                            }
                        }

                        addLine(body, "Halı: " + count + " adet", 14, false, Gravity.START);
                        addLine(body, "Toplam Tutar: " + money(total), 14, true, Gravity.START);

                        addLine(
                            body,
                            "Veresiye: " + money(Math.max(0, total - paid(order))),
                            14,
                            false,
                            Gravity.START
                        );
                    }
                }
            }

            scroll.addView(body);
            card.addView(scroll, new LinearLayout.LayoutParams(-1, dp(210)));

            LinearLayout actions = new LinearLayout(this);
            actions.setGravity(Gravity.CENTER);
            actions.setOrientation(LinearLayout.HORIZONTAL);

            if (customer == null) {
                addAction(actions, "KAYIT OLUŞTUR", "create_customer", phone, customerId, orderId);
            } else if (order == null) {
                addAction(actions, "SİPARİŞ OLUŞTUR", "create_order", phone, customerId, orderId);
            } else {
                addAction(actions, "SİPARİŞİ GÖR", "view_order", phone, customerId, orderId);
            }

            addAction(actions, "MESAJ", "message", phone, customerId, orderId);
            card.addView(actions);

            // Drag the card from its header; buttons and close remain tappable.
            header.setOnTouchListener((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = cardParams.x;
                    startY = cardParams.y;
                    return true;
                }

                if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    cardParams.x = startX + (int) (e.getRawX() - downX);
                    cardParams.y = startY + (int) (e.getRawY() - downY);

                    try {
                        windowManager.updateViewLayout(callerView, cardParams);
                    } catch (Exception ignored) {
                    }

                    return true;
                }

                return e.getAction() == MotionEvent.ACTION_UP;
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

            cardParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            cardParams.y = dp(70);

            windowManager.addView(callerView, cardParams);

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Caller card error", e);
            showCallerNotification(phone);
        }
    }

    private double paid(JSONObject o) {
        double p = 0;
        JSONArray a = o.optJSONArray("payments");

        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);

                if (x != null) {
                    p += x.optDouble("amt", 0);
                }
            }
        }

        return p;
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
        box.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addAction(
        LinearLayout row,
        String label,
        String action,
        String phone,
        String cid,
        String oid
    ) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(10);
        b.setTextColor(Color.WHITE);

        b.setBackgroundTintList(
            android.content.res.ColorStateList.valueOf(0xFF1D6BB3)
        );

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            0,
            dp(48),
            1
        );

        lp.setMargins(dp(3), dp(5), dp(3), 0);
        row.addView(b, lp);

        b.setOnClickListener(v -> {
            if (action.equals("message")) {
                try {
                    String digits = phoneKey(phone);

                    Intent i = new Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://wa.me/90" + digits)
                    );

                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);

                } catch (Exception e) {
                    android.util.Log.e("AslanHali", "WhatsApp open error", e);
                }

                return;
            }

            Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());

            if (i != null) {
                i.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
                );

                i.putExtra("aslan_action", action);
                i.putExtra("customer_id", cid);
                i.putExtra("order_id", oid);
                i.putExtra("caller_number", phone);

                startActivity(i);
            }
        });
    }

    private void removeCallerCard() {
        try {
            if (callerView != null && windowManager != null) {
                windowManager.removeView(callerView);
            }
        } catch (Exception ignored) {
        }

        callerView = null;
    }

    private void showCallerNotification(String phone) {
        String channel = "aslan_incoming_calls";

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel(
                channel,
                "Gelen Aramalar",
                NotificationManager.IMPORTANCE_HIGH
            );

            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                .createNotificationChannel(c);
        }

        JSONObject customer = findCustomer(phone);

        String title = customer == null
            ? "Yeni Müşteri"
            : customer.optString("name", "Kayıtlı Müşteri");

        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pi = null;

        if (launch != null) {
            launch.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
            );

            launch.putExtra("caller_number", phone);

            int f = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);

            pi = PendingIntent.getActivity(
                this,
                phone.hashCode(),
                launch,
                f
            );
        }

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, channel)
            .setSmallIcon(getApplicationInfo().icon)
            .setContentTitle(title)
            .setContentText("Gelen arama: " + phone)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setDefaults(Notification.DEFAULT_ALL);

        if (pi != null) {
            b.setContentIntent(pi);
        }

        NotificationManager m =
            (NotificationManager) getSystemService(NOTIFICATION_SERVICE);

        if (m != null) {
            m.notify(7101, b.build());
        }
    }
}
