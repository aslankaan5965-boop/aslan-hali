package com.aslanhali.app;

import android.telecom.Call;
import android.content.SharedPreferences;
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
import android.view.ViewGroup;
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

    private WindowManager windowManager;
    private View callerView;
    private WindowManager.LayoutParams cardParams;
    private float dragDownRawX, dragDownRawY;
    private int dragStartX, dragStartY;
    private boolean cardMoved;

    @Override
    public void onScreenCall(Call.Details details) {
        String phone = "";

        try {
            Uri handle = details.getHandle();
            if (handle != null) {
                phone = handle.getSchemeSpecificPart();
            }
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Numara okuma hatası", e);
        }

        try {
            CallResponse response = new CallResponse.Builder()
                    .setDisallowCall(false)
                    .setRejectCall(false)
                    .setSkipCallLog(false)
                    .setSkipNotification(false)
                    .build();

            respondToCall(details, response);

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Arama yanıt hatası", e);
        }

        final String incomingPhone = phone;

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
                android.util.Log.e("AslanHali", "Ekran hatası", e);
                showCallerNotification(incomingPhone);
            }
        });
    }

    private void saveCallHistory(String phone) {
        try {
            SharedPreferences p = getSharedPreferences(
                    "AslanCallHistory", MODE_PRIVATE
            );

            JSONArray a = new JSONArray(p.getString("calls", "[]"));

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

            p.edit().putString("calls", recent.toString()).apply();

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Geçmiş kayıt hatası", e);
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

                if (c != null &&
                        key.equals(phoneKey(c.optString("phone")))) {
                    return c;
                }
            }

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Müşteri arama hatası", e);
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

                if (!(status.equals("taslak")
                        || status.equals("beklemede")
                        || status.equals("yikamada")
                        || status.equals("dagitim")
                        || status.equals("hazir"))) {
                    continue;
                }

                if (!cid.isEmpty()
                        && !cid.equals(o.optString("cid", ""))) {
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
            android.util.Log.e("AslanHali", "Sipariş arama hatası", e);
            return null;
        }
    }

    private double orderTotal(JSONObject o) {
        if (o.has("total")) {
            return o.optDouble("total", 0);
        }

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

                if (!cid.isEmpty()
                        && !cid.equals(o.optString("cid", ""))) {
                    continue;
                }

                if (!o.optString("status").equals("borc")) {
                    continue;
                }

                double total = orderTotal(o);

                JSONArray pays = o.optJSONArray("payments");

                if (pays != null) {
                    for (int j = 0; j < pays.length(); j++) {
                        JSONObject payment = pays.optJSONObject(j);

                        if (payment != null) {
                            total -= payment.optDouble("amt", 0);
                        }
                    }
                }

                debt += Math.max(0, total);
            }

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Borç hesaplama hatası", e);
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

    private GradientDrawable roundRect(
            int color,
            int radius,
            int strokeColor,
            int strokeWidth
    ) {
        GradientDrawable d = new GradientDrawable();

        d.setColor(color);
        d.setCornerRadius(radius);

        if (strokeWidth > 0) {
            d.setStroke(strokeWidth, strokeColor);
        }

        return d;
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
                windowManager = (WindowManager)
                        getSystemService(WINDOW_SERVICE);
            }

            removeCallerCard();

            JSONObject customer = findCustomer(phone);
            JSONObject order = customer == null
                    ? null
                    : latestOpenOrder(customer);

            // YENİ MÜŞTERİ KARTI
            if (customer == null) {

                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);

                card.setBackground(
                        roundRect(
                                0xFFFFFFFF,
                                dp(18),
                                0xFF6EA9E8,
                                dp(1)
                        )
                );

                card.setClipToOutline(true);

                // ÜST BAŞLIK
                LinearLayout brandBand = new LinearLayout(this);

                brandBand.setGravity(Gravity.CENTER_VERTICAL);
                brandBand.setPadding(
                        dp(8), dp(4), dp(5), dp(4)
                );
                brandBand.setBackgroundColor(0xFF15549A);

                TextView lion = new TextView(this);
                lion.setText("♛\n♌");
                lion.setGravity(Gravity.CENTER);
                lion.setTextColor(Color.WHITE);
                lion.setTextSize(16);
                lion.setTypeface(Typeface.DEFAULT_BOLD);

                brandBand.addView(
                        lion,
                        new LinearLayout.LayoutParams(
                                dp(38), dp(42)
                        )
                );

                View divider = new View(this);
                divider.setBackgroundColor(Color.WHITE);

                LinearLayout.LayoutParams divLp =
                        new LinearLayout.LayoutParams(
                                dp(1), dp(36)
                        );

                divLp.setMargins(dp(5), 0, dp(8), 0);

                brandBand.addView(divider, divLp);

                TextView brand = new TextView(this);
                brand.setText("ASLAN HALI YIKAMA");
                brand.setTextColor(Color.WHITE);
                brand.setTextSize(16);
                brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                brand.setSingleLine(true);
                brand.setGravity(Gravity.CENTER_VERTICAL);

                brandBand.addView(
                        brand,
                        new LinearLayout.LayoutParams(0, -2, 1)
                );

                TextView close = new TextView(this);
                close.setText("✕");
                close.setTextColor(Color.WHITE);
                close.setTextSize(18);
                close.setGravity(Gravity.CENTER);
                close.setOnClickListener(v -> removeCallerCard());

                brandBand.addView(
                        close,
                        new LinearLayout.LayoutParams(
                                dp(28), dp(32)
                        )
                );

                card.addView(brandBand);

                // TELEFON BANDI
                LinearLayout phoneBand = new LinearLayout(this);

                phoneBand.setGravity(Gravity.CENTER);
                phoneBand.setPadding(
                        dp(6), dp(3), dp(6), dp(3)
                );
                phoneBand.setBackgroundColor(0xFFE5F0FF);

                TextView phoneIcon = new TextView(this);
                phoneIcon.setText("☎");
                phoneIcon.setTextColor(0xFF15549A);
                phoneIcon.setTextSize(22);
                phoneIcon.setPadding(0, 0, dp(12), 0);

                phoneBand.addView(phoneIcon);

                TextView phoneText = new TextView(this);
                phoneText.setText(phone);
                phoneText.setTextColor(0xFF123D78);
                phoneText.setTextSize(18);
                phoneText.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                phoneText.setGravity(Gravity.CENTER);

                phoneBand.addView(phoneText);
                card.addView(phoneBand);

                // MÜŞTERİ BİLGİLERİ
                LinearLayout content = new LinearLayout(this);

                content.setOrientation(LinearLayout.VERTICAL);
                content.setPadding(
                        dp(10), dp(5), dp(10), dp(5)
                );

                TextView badge = new TextView(this);
                badge.setText("YENİ MÜŞTERİ");
                badge.setTextColor(0xFF092D70);
                badge.setTextSize(16);
                badge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                badge.setGravity(Gravity.CENTER);
                badge.setPadding(
                        dp(8), dp(4), dp(8), dp(4)
                );

                badge.setBackground(
                        roundRect(
                                0xFFD8E9FF,
                                dp(24),
                                0x00FFFFFF,
                                0
                        )
                );

                LinearLayout.LayoutParams badgeLp =
                        new LinearLayout.LayoutParams(-1, -2);

                badgeLp.setMargins(
                        dp(18), 0, dp(18), dp(3)
                );

                content.addView(badge, badgeLp);

                View line = new View(this);
                line.setBackgroundColor(0xFFB7D5F8);

                LinearLayout.LayoutParams lineLp =
                        new LinearLayout.LayoutParams(-1, dp(2));

                lineLp.setMargins(0, 0, 0, dp(3));

                content.addView(line, lineLp);

                addStyledInfo(
                        content,
                        "▤",
                        "Sipariş No: Yok"
                );

                addStyledInfo(
                        content,
                        "●",
                        "Adres: Kayıtlı değil."
                );

                // UYARI BANDI
                LinearLayout alert = new LinearLayout(this);

                alert.setGravity(Gravity.CENTER_VERTICAL);
                alert.setPadding(
                        dp(6), dp(5), dp(6), dp(5)
                );

                alert.setBackground(
                        roundRect(
                                0xFFE4F0FF,
                                dp(18),
                                0x00FFFFFF,
                                0
                        )
                );

                TextView alertIcon = new TextView(this);

                alertIcon.setText("!");
                alertIcon.setTextColor(Color.WHITE);
                alertIcon.setTextSize(18);
                alertIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                alertIcon.setGravity(Gravity.CENTER);

                alertIcon.setBackground(
                        roundRect(
                                0xFF15549A,
                                dp(40),
                                0x00FFFFFF,
                                0
                        )
                );

                alert.addView(
                        alertIcon,
                        new LinearLayout.LayoutParams(
                                dp(30), dp(30)
                        )
                );

                TextView alertText = new TextView(this);

                alertText.setText("Bu numara kayıtlı değil.");
                alertText.setTextColor(0xFF092D70);
                alertText.setTextSize(13);
                alertText.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                alertText.setPadding(dp(8), 0, 0, 0);

                alert.addView(
                        alertText,
                        new LinearLayout.LayoutParams(0, -2, 1)
                );

                LinearLayout.LayoutParams alertLp =
                        new LinearLayout.LayoutParams(-1, -2);

                alertLp.setMargins(
                        0, dp(5), 0, dp(5)
                );

                content.addView(alert, alertLp);

                card.addView(content);

                // ALT BUTONLAR
                LinearLayout actions = new LinearLayout(this);

                actions.setGravity(Gravity.CENTER);
                actions.setPadding(
                        dp(6), dp(1), dp(6), dp(6)
                );

                addStyledAction(
                        actions,
                        "＋ KAYIT OLUŞTUR",
                        "create_customer",
                        phone,
                        "",
                        "",
                        0xFF15549A
                );

                addStyledAction(
                        actions,
                        "● MESAJ",
                        "message",
                        phone,
                        "",
                        "",
                        0xFF2675D2
                );

                card.addView(actions);

                callerView = card;

                int type = Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;

                int screenWidth =
                        getResources().getDisplayMetrics().widthPixels;

                cardParams = new WindowManager.LayoutParams(
                        screenWidth - dp(28),
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT
                );

                cardParams.gravity =
                        Gravity.TOP | Gravity.CENTER_HORIZONTAL;

                cardParams.y = dp(55);

                enableDragging(callerView);
                windowManager.addView(callerView, cardParams);

                return;
            }

            // KAYITLI MÜŞTERİ KARTI - yeni müşteri kartıyla aynı boyut ve tasarım
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(
                    roundRect(0xFFFFFFFF, dp(18), 0xFF6EA9E8, dp(1))
            );
            card.setClipToOutline(true);

            String customerId = customer.optString("id", "");
            String orderId = order == null ? "" : order.optString("id", "");
            String customerName = customer.optString("name", "Kayıtlı Müşteri");
            String addr = customer.optString("addr", "").trim();
            if (addr.isEmpty() && order != null) {
                addr = order.optString("addr", "").trim();
            }

            // ÜST BAŞLIK
            LinearLayout brandBand = new LinearLayout(this);
            brandBand.setGravity(Gravity.CENTER_VERTICAL);
            brandBand.setPadding(dp(8), dp(4), dp(5), dp(4));
            brandBand.setBackgroundColor(0xFF15549A);

            TextView lion = new TextView(this);
            lion.setText("♛\n♌");
            lion.setGravity(Gravity.CENTER);
            lion.setTextColor(Color.WHITE);
            lion.setTextSize(16);
            lion.setTypeface(Typeface.DEFAULT_BOLD);
            brandBand.addView(lion, new LinearLayout.LayoutParams(dp(38), dp(42)));

            View divider = new View(this);
            divider.setBackgroundColor(Color.WHITE);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(dp(1), dp(36));
            divLp.setMargins(dp(5), 0, dp(8), 0);
            brandBand.addView(divider, divLp);

            TextView brand = new TextView(this);
            brand.setText("ASLAN HALI YIKAMA");
            brand.setTextColor(Color.WHITE);
            brand.setTextSize(16);
            brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            brand.setSingleLine(true);
            brand.setGravity(Gravity.CENTER_VERTICAL);
            brandBand.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));

            TextView close = new TextView(this);
            close.setText("✕");
            close.setTextColor(Color.WHITE);
            close.setTextSize(18);
            close.setGravity(Gravity.CENTER);
            close.setOnClickListener(v -> removeCallerCard());
            brandBand.addView(close, new LinearLayout.LayoutParams(dp(28), dp(32)));
            card.addView(brandBand);

            // TELEFON BANDI
            LinearLayout phoneBand = new LinearLayout(this);
            phoneBand.setGravity(Gravity.CENTER);
            phoneBand.setPadding(dp(6), dp(3), dp(6), dp(3));
            phoneBand.setBackgroundColor(0xFFE5F0FF);

            TextView phoneIcon = new TextView(this);
            phoneIcon.setText("☎");
            phoneIcon.setTextColor(0xFF15549A);
            phoneIcon.setTextSize(22);
            phoneIcon.setPadding(0, 0, dp(12), 0);
            phoneBand.addView(phoneIcon);

            TextView phoneText = new TextView(this);
            phoneText.setText(phone);
            phoneText.setTextColor(0xFF123D78);
            phoneText.setTextSize(18);
            phoneText.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            phoneText.setGravity(Gravity.CENTER);
            phoneBand.addView(phoneText);
            card.addView(phoneBand);

            // MÜŞTERİ BİLGİLERİ
            LinearLayout content = new LinearLayout(this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setPadding(dp(10), dp(5), dp(10), dp(5));

            TextView badge = new TextView(this);
            badge.setText(order == null ? "YENİ SİPARİŞ İÇİN ARIYOR" : "KAYITLI MÜŞTERİ");
            badge.setTextColor(order == null ? 0xFF805000 : 0xFF092D70);
            badge.setTextSize(15);
            badge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(dp(8), dp(3), dp(8), dp(3));
            badge.setBackground(roundRect(order == null ? 0xFFFFE9BD : 0xFFD8E9FF,
                    dp(24), 0x00FFFFFF, 0));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(-1, -2);
            badgeLp.setMargins(dp(18), 0, dp(18), dp(3));
            content.addView(badge, badgeLp);

            View line = new View(this);
            line.setBackgroundColor(0xFFB7D5F8);
            LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-1, dp(2));
            lineLp.setMargins(0, 0, 0, dp(3));
            content.addView(line, lineLp);

            addStyledInfo(content, "👤", customerName);
            addStyledInfo(content, "●", "Adres: " + (addr.isEmpty() ? "Kayıtlı değil" : addr));

            if (order != null) {
                addStyledInfo(content, "▤", "Sipariş No: " + order.optString("no", "-"));
                String status = order.optString("status", "");
                String statusText;
                if (status.equals("yikamada")) statusText = "Yıkama bölümünde";
                else if (status.equals("dagitim")) statusText = "Dağıtımda";
                else if (status.equals("hazir")) statusText = "Hazır";
                else if (status.equals("beklemede")) statusText = "Beklemede";
                else if (status.equals("taslak")) statusText = "Sipariş açık";
                else statusText = status.isEmpty() ? "Sipariş açık" : status;
                addStyledInfo(content, "◷", "Durum: " + statusText);
                double total = orderTotal(order);
                if (total > 0) addStyledInfo(content, "₺", "Toplam: " + money(total));
                addStyledInfo(content, "₺", "Veresiye: " + money(Math.max(0,
                        order.has("rest") ? order.optDouble("rest", 0) : total - paid(order))));
            } else {
                addStyledInfo(content, "＋", "Bu müşterinin açık siparişi bulunmuyor.");
                addStyledInfo(content, "₺", "Mevcut veresiye: " + money(customerDebt(customer)));
            }

            card.addView(content);

            // ALT BUTONLAR
            LinearLayout actions = new LinearLayout(this);
            actions.setGravity(Gravity.CENTER);
            actions.setPadding(dp(6), dp(1), dp(6), dp(6));

            if (order == null) {
                // Yeni Sipariş butonu önce Oluştur / İptal seçeneklerini açar.
                Button newOrderButton = createStyledButton("＋ YENİ SİPARİŞ", 0xFF15549A);
                LinearLayout.LayoutParams newOrderLp = new LinearLayout.LayoutParams(
                        0, dp(42), 1.35f);
                newOrderLp.setMargins(dp(4), 0, dp(4), 0);
                actions.addView(newOrderButton, newOrderLp);

                Button messageButton = createStyledButton("● MESAJ", 0xFF2675D2);
                LinearLayout.LayoutParams messageLp = new LinearLayout.LayoutParams(
                        0, dp(42), 1f);
                messageLp.setMargins(dp(4), 0, dp(4), 0);
                actions.addView(messageButton, messageLp);
                messageButton.setOnClickListener(v -> openWhatsApp(phone));

                LinearLayout orderChoices = new LinearLayout(this);
                orderChoices.setGravity(Gravity.CENTER);
                orderChoices.setPadding(dp(6), 0, dp(6), dp(6));
                orderChoices.setVisibility(View.GONE);

                Button createButton = createStyledButton("✓ OLUŞTUR", 0xFF218838);
                Button cancelButton = createStyledButton("✕ İPTAL", 0xFF777777);
                LinearLayout.LayoutParams choiceLp = new LinearLayout.LayoutParams(
                        0, dp(38), 1f);
                choiceLp.setMargins(dp(4), 0, dp(4), 0);
                orderChoices.addView(createButton, new LinearLayout.LayoutParams(choiceLp));
                orderChoices.addView(cancelButton, new LinearLayout.LayoutParams(choiceLp));

                newOrderButton.setOnClickListener(v -> {
                    orderChoices.setVisibility(orderChoices.getVisibility() == View.VISIBLE
                            ? View.GONE : View.VISIBLE);
                });
                cancelButton.setOnClickListener(v -> orderChoices.setVisibility(View.GONE));
                createButton.setOnClickListener(v -> launchCallerAction(
                        "create_order", phone, customerId, orderId));

                card.addView(actions);
                card.addView(orderChoices);
            } else {
                addStyledAction(actions, "SİPARİŞİ GÖR", "view_order",
                        phone, customerId, orderId, 0xFF15549A);
                addStyledAction(actions, "● MESAJ", "message",
                        phone, customerId, orderId, 0xFF2675D2);
                card.addView(actions);
            }
            callerView = card;

            int type = Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            int screenWidth = getResources().getDisplayMetrics().widthPixels;
            cardParams = new WindowManager.LayoutParams(
                    screenWidth - dp(28),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            cardParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            cardParams.y = dp(55);

            enableDragging(callerView);
            windowManager.addView(callerView, cardParams);

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Kart hatası", e);
            showCallerNotification(phone);
        }
    }

    // Kartın tüm alanlarından sürükleme; butonlara dokununca tıklama korunur.
    private void enableDragging(View view) {
        if (view == null) return;

        view.setOnTouchListener((touchedView, event) -> {
            if (cardParams == null || windowManager == null) return false;

            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    dragDownRawX = event.getRawX();
                    dragDownRawY = event.getRawY();
                    dragStartX = cardParams.x;
                    dragStartY = cardParams.y;
                    cardMoved = false;
                    return true;

                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - dragDownRawX;
                    float dy = event.getRawY() - dragDownRawY;
                    if (Math.abs(dx) > dp(4) || Math.abs(dy) > dp(4)) {
                        cardMoved = true;
                        cardParams.x = dragStartX + (int) dx;
                        cardParams.y = dragStartY + (int) dy;
                        try {
                            windowManager.updateViewLayout(callerView, cardParams);
                        } catch (Exception e) {
                            android.util.Log.e("AslanHali", "Kart taşıma hatası", e);
                        }
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                    if (!cardMoved) touchedView.performClick();
                    return true;

                case MotionEvent.ACTION_CANCEL:
                    return true;
            }
            return true;
        });

        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                enableDragging(group.getChildAt(i));
            }
        }
    }

    private void addStyledInfo(
            LinearLayout parent,
            String icon,
            String label
    ) {
        LinearLayout row = new LinearLayout(this);

        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(1), dp(2), dp(1));

        TextView i = new TextView(this);

        i.setText(icon);
        i.setTextColor(0xFF15549A);
        i.setTextSize(18);
        i.setGravity(Gravity.CENTER);

        row.addView(
                i,
                new LinearLayout.LayoutParams(dp(30), dp(30))
        );

        TextView t = new TextView(this);

        t.setText(label);
        t.setTextColor(0xFF102E68);
        t.setTextSize(13);

        row.addView(
                t,
                new LinearLayout.LayoutParams(0, -2, 1)
        );

        parent.addView(row);
    }

    private Button createStyledButton(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(10);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(roundRect(color, dp(18), 0x00FFFFFF, 0));
        return b;
    }

    private void openWhatsApp(String phone) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://wa.me/90" + phoneKey(phone)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "WhatsApp açma hatası", e);
        }
    }

    private void launchCallerAction(String action, String phone, String cid, String oid) {
        Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("aslan_action", action);
        i.putExtra("customer_id", cid);
        i.putExtra("order_id", oid);
        i.putExtra("caller_number", phone);
        startActivity(i);
    }

    private void addStyledAction(
            LinearLayout row,
            String label,
            String action,
            String phone,
            String cid,
            String oid,
            int color
    ) {
        Button b = new Button(this);

        b.setText(label);
        b.setTextSize(10);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);

        b.setBackground(
                roundRect(color, dp(18), 0x00FFFFFF, 0)
        );

        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        0,
                        dp(42),
                        action.equals("message") ? 1 : 1.35f
                );

        lp.setMargins(dp(4), 0, dp(4), 0);

        row.addView(b, lp);

        b.setOnClickListener(v -> {

            if (action.equals("message")) {
                try {
                    Intent i = new Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/90" + phoneKey(phone))
                    );

                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);

                } catch (Exception e) {
                    android.util.Log.e(
                            "AslanHali",
                            "WhatsApp açma hatası",
                            e
                    );
                }

                return;
            }

            Intent i = getPackageManager()
                    .getLaunchIntentForPackage(getPackageName());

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

        box.addView(
                t,
                new LinearLayout.LayoutParams(-1, -2)
        );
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

        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, dp(48), 1);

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
                    android.util.Log.e(
                            "AslanHali",
                            "WhatsApp açma hatası",
                            e
                    );
                }

                return;
            }

            Intent i = getPackageManager()
                    .getLaunchIntentForPackage(getPackageName());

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

        Intent launch = getPackageManager()
                .getLaunchIntentForPackage(getPackageName());

        PendingIntent pi = null;

        if (launch != null) {
            launch.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
            );

            launch.putExtra("caller_number", phone);

            int f = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 23
                    ? PendingIntent.FLAG_IMMUTABLE
                    : 0);

            pi = PendingIntent.getActivity(
                    this,
                    phone.hashCode(),
                    launch,
                    f
            );
        }

        NotificationCompat.Builder b =
                new NotificationCompat.Builder(this, channel)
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
