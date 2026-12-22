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
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import androidx.core.app.NotificationCompat;
import org.json.JSONArray;
import org.json.JSONObject;

public class CallScreeningService extends android.telecom.CallScreeningService {

    // static: yeni aramada servis yeniden kurulsa da ekrandaki kart bulunup kaldırılır.
    private static WindowManager windowManager;
    private static View callerView;
    private static final Handler CALL_WATCH = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams cardParams;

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

        // Kartı, aramaya yanıt vermeden ve veri okumadan ÖNCE ekrana koy.
        // Ekranda pencere olunca sistem uygulamayı arka planda yavaşlatmaz.
        if (Build.VERSION.SDK_INT >= 26 && Settings.canDrawOverlays(this)) {
            showLoadingCard(phone);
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
                // Önce arama kartını göster; geçmiş kaydı kartın açılmasını bekletmesin.
                if (Build.VERSION.SDK_INT >= 23
                        && Settings.canDrawOverlays(this)) {
                    showCallerCard(incomingPhone);
                } else {
                    showCallerNotification(incomingPhone);
                }
            } catch (Exception e) {
                android.util.Log.e("AslanHali", "Ekran hatası", e);
                showCallerNotification(incomingPhone);
            } finally {
                // SharedPreferences/JSON geçmiş işlemini ana iş parçacığından çıkar.
                new Thread(() -> saveCallHistory(incomingPhone),
                        "AslanCallHistorySave").start();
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
        String key = phoneKey(phone);
        if (key.isEmpty()) return null;

        String prefix = key + "\t";

        try (java.io.BufferedReader r = new java.io.BufferedReader(
                new java.io.InputStreamReader(
                        new java.io.FileInputStream(
                                new java.io.File(getFilesDir(), "caller_index.txt")),
                        "UTF-8"))) {
            String line;

            while ((line = r.readLine()) != null) {
                if (line.startsWith(prefix)) {
                    return new JSONObject(line.substring(prefix.length()));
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

    // Kartın yüksekliğini ölçüp ekranın ortasına yerleştirir.
    private int centerY(View v, int width) {
        v.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = getResources().getDisplayMetrics().heightPixels;
        return Math.max(0, (h - v.getMeasuredHeight()) / 2);
    }

    // Müşteri bilgisi hazır olana kadar görünen küçük kart.
    private void showLoadingCard(String phone) {
        try {
            if (windowManager == null) {
                windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            }
            removeCallerCard();

            TextView t = text("ASLAN HALI YIKAMA\n☎ " + phone + "\nBilgiler yükleniyor…", 16, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(12), dp(14), dp(12), dp(14));
            t.setBackground(roundRect(0xFF15549A, dp(18), 0x00FFFFFF, 0));
            t.setOnClickListener(v -> removeCallerCard());

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    getResources().getDisplayMetrics().widthPixels - dp(28),
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = dp(14);
            lp.y = centerY(t, lp.width);

            callerView = t;
            present(t, lp);
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Ön kart hatası", e);
        }
    }

    // Çağrı geldiğinde SharedPreferences/JSON taramasını ana iş parçacığında
    // yapma. Önce arka planda müşteri ve açık siparişi bul, sonra kartı UI
    // iş parçacığında oluştur. Böylece arama ekranı ve dokunmalar bloke olmaz.
    private void showCallerCard(String phone) {
        final String incomingPhone = phone == null ? "" : phone;
        new Thread(() -> {
            JSONObject customer = findCustomer(incomingPhone);
            JSONObject order = customer == null ? null : latestOpenOrder(customer);
            new Handler(Looper.getMainLooper()).post(() ->
                    showCallerCardWithData(incomingPhone, customer, order));
        }, "AslanCallerLookup").start();
    }

    private void showCallerCardWithData(String phone, JSONObject customer, JSONObject order) {
        try {
            if (windowManager == null) {
                windowManager = (WindowManager)
                        getSystemService(WINDOW_SERVICE);
            }

            removeCallerCard();

            // Müşteri/sipariş bilgileri arka planda hazırlandı.
            // YENİ MÜŞTERİ KARTI
            if (customer == null) {

                DraggableCardLayout card = new DraggableCardLayout();
                card.setOrientation(LinearLayout.VERTICAL);

                card.setBackground(
                        roundRect(
                                0xFFFFFFFF,
                                dp(18),
                                0xFF2878D0,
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

                cardParams.gravity = Gravity.TOP | Gravity.LEFT;
                cardParams.x = dp(14);
                cardParams.y = centerY(callerView, cardParams.width);

                present(callerView, cardParams);

                return;
            }

            // KAYITLI MÜŞTERİ KARTI — Yeni Müşteri kartıyla aynı görsel dil
            DraggableCardLayout card = new DraggableCardLayout();
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(roundRect(0xFFFFFFFF, dp(18), 0xFF2878D0, dp(1)));
            card.setClipToOutline(true);

            // ÜST BAŞLIK BANDI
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

            ScrollView scroll = new ScrollView(this);

            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(10), dp(5), dp(10), dp(5));

            String customerId = customer.optString("id", "");
            String orderId = "";
            boolean noPriceOrder = order != null &&
                    (order.optString("status", "").equals("taslak") || orderTotal(order) <= 0);


            String addr = customer.optString("addr", "").trim();

            String statusLabel = "";
            int statusBackground = 0x00000000;
            int statusBorder = 0x00000000;
            int statusText = 0xFF123D78;

            // Müşteri adı, Yeni Müşteri kartındaki başlık rozetiyle aynı biçimde gösterilir.
            TextView customerNameBadge = new TextView(this);
            customerNameBadge.setText(customer.optString("name", "Kayıtlı Müşteri"));
            customerNameBadge.setTextColor(0xFF092D70);
            customerNameBadge.setTextSize(16);
            customerNameBadge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            customerNameBadge.setGravity(Gravity.CENTER);
            customerNameBadge.setPadding(dp(8), dp(4), dp(8), dp(4));
            customerNameBadge.setBackground(
                    roundRect(0xFFD8E9FF, dp(24), 0x00FFFFFF, 0)
            );
            LinearLayout.LayoutParams customerNameLp =
                    new LinearLayout.LayoutParams(-1, -2);
            customerNameLp.setMargins(dp(18), 0, dp(18), dp(3));
            body.addView(customerNameBadge, customerNameLp);

            View customerNameLine = new View(this);
            customerNameLine.setBackgroundColor(0xFFB7D5F8);
            LinearLayout.LayoutParams customerNameLineLp =
                    new LinearLayout.LayoutParams(-1, dp(2));
            customerNameLineLp.setMargins(0, 0, 0, dp(3));
            body.addView(customerNameLine, customerNameLineLp);

            if (order == null) {

                // Yeni Müşteri kartındaki Sipariş No satırının yerine kayıtlı adres gösterilir.
                addStyledInfo(
                        body,
                        "⌂",
                        "Adres: " + (addr.isEmpty() ? "Kayıtlı değil" : addr)
                );

                // Yeni Müşteri kartındaki uyarı bandıyla aynı tasarım.
                LinearLayout noOpenOrderAlert = new LinearLayout(this);
                noOpenOrderAlert.setGravity(Gravity.CENTER_VERTICAL);
                noOpenOrderAlert.setPadding(dp(6), dp(5), dp(6), dp(5));
                noOpenOrderAlert.setBackground(
                        roundRect(0xFFE4F0FF, dp(18), 0x00FFFFFF, 0)
                );

                TextView noOpenOrderIcon = new TextView(this);
                noOpenOrderIcon.setText("!");
                noOpenOrderIcon.setTextColor(Color.WHITE);
                noOpenOrderIcon.setTextSize(18);
                noOpenOrderIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                noOpenOrderIcon.setGravity(Gravity.CENTER);
                noOpenOrderIcon.setBackground(
                        roundRect(0xFF15549A, dp(40), 0x00FFFFFF, 0)
                );
                noOpenOrderAlert.addView(
                        noOpenOrderIcon,
                        new LinearLayout.LayoutParams(dp(30), dp(30))
                );

                TextView noOpenOrderText = new TextView(this);
                noOpenOrderText.setText("Açık Siparişi Bulunmamaktadır");
                noOpenOrderText.setTextColor(0xFF092D70);
                noOpenOrderText.setTextSize(13);
                noOpenOrderText.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                noOpenOrderText.setPadding(dp(8), 0, 0, 0);
                noOpenOrderAlert.addView(
                        noOpenOrderText,
                        new LinearLayout.LayoutParams(0, -2, 1)
                );

                LinearLayout.LayoutParams noOpenOrderAlertLp =
                        new LinearLayout.LayoutParams(-1, -2);
                noOpenOrderAlertLp.setMargins(0, dp(5), 0, dp(5));
                body.addView(noOpenOrderAlert, noOpenOrderAlertLp);

            } else {

                orderId = order.optString("id", "");

                // Siparişin bulunduğu bölüm, alttaki pasif durum butonunda gösterilir.
                String orderStatus = order.optString("status", "").trim();

                if (orderStatus.equals("yikamada")) {
                    statusLabel = "YIKAMA";
                    // Açık yeşil
                    statusBackground = 0xFFD9F3E2;
                    statusBorder = 0xFF62B77A;
                    statusText = 0xFF155B32;
                } else if (orderStatus.equals("dagitim") || orderStatus.equals("hazir")) {
                    statusLabel = "DAĞITIM";
                    // Açık mor
                    statusBackground = 0xFFEADFF8;
                    statusBorder = 0xFFB99AE6;
                    statusText = 0xFF68409A;
                } else if (orderStatus.equals("beklemede")) {
                    statusLabel = "BEKLEME";
                    // Turuncu
                    statusBackground = 0xFFFFD7A3;
                    statusBorder = 0xFFFFA64D;
                    statusText = 0xFF874400;
                }

                // İstenen sıralama: telefon (üst bantta), ad soyad, adres, ardından sipariş bilgisi.
                addLine(
                        body,
                        "Adres: " +
                                (addr.isEmpty()
                                        ? order.optString("addr", "Kayıtlı değil")
                                        : addr),
                        14,
                        true,
                        Gravity.START
                );

                if (noPriceOrder) {
                    // Kayıtsız/siparişsiz müşteri kartındaki uyarıyla aynı ölçü ve görünüm.
                    LinearLayout noPriceAlert = new LinearLayout(this);
                    noPriceAlert.setGravity(Gravity.CENTER_VERTICAL);
                    noPriceAlert.setPadding(dp(6), dp(5), dp(6), dp(5));
                    noPriceAlert.setBackground(
                            roundRect(0xFFE4F0FF, dp(18), 0x00FFFFFF, 0)
                    );

                    TextView noPriceIcon = new TextView(this);
                    noPriceIcon.setText("!");
                    noPriceIcon.setTextColor(Color.WHITE);
                    noPriceIcon.setTextSize(18);
                    noPriceIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                    noPriceIcon.setGravity(Gravity.CENTER);
                    noPriceIcon.setBackground(
                            roundRect(0xFF15549A, dp(40), 0x00FFFFFF, 0)
                    );
                    noPriceAlert.addView(
                            noPriceIcon,
                            new LinearLayout.LayoutParams(dp(30), dp(30))
                    );

                    TextView noPriceText = new TextView(this);
                    noPriceText.setText("Sipariş No: " + order.optString("no", "-")
                            + "  Henüz Fiyat Bilgisi Girilmedi.");
                    noPriceText.setTextColor(0xFF092D70);
                    noPriceText.setTextSize(12);
                    noPriceText.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                    noPriceText.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    noPriceText.setSingleLine(true);
                    noPriceText.setPadding(dp(8), 0, 0, 0);
                    noPriceAlert.addView(
                            noPriceText,
                            new LinearLayout.LayoutParams(0, -2, 1)
                    );

                    LinearLayout.LayoutParams noPriceAlertLp =
                            new LinearLayout.LayoutParams(-1, -2);
                    noPriceAlertLp.setMargins(0, dp(5), 0, dp(5));
                    body.addView(noPriceAlert, noPriceAlertLp);
                }

                JSONArray items = order.optJSONArray("items");
                if (!noPriceOrder && items != null && items.length() > 0) {
                    double totalCount = 0;
                    double totalArea = 0;
                    double totalPrice = 0;

                    for (int i = 0; i < items.length(); i++) {
                        JSONObject it = items.optJSONObject(i);
                        if (it == null) continue;

                        double itemCount = Math.max(1, it.optDouble("count", 1));
                        double itemArea = it.optDouble("area", 0);
                        double itemPrice = it.optDouble("price", 0);
                        boolean byArea = it.optString("unit").equals("m2");

                        totalCount += itemCount;
                        totalArea += itemArea;
                        totalPrice += itemPrice * (byArea ? itemArea : itemCount);
                    }

                    String countText = (totalCount == Math.floor(totalCount))
                            ? String.valueOf((int) totalCount)
                            : String.format(java.util.Locale.forLanguageTag("tr-TR"), "%.1f", totalCount);
                    String areaText = (totalArea == Math.floor(totalArea))
                            ? String.valueOf((int) totalArea)
                            : String.format(java.util.Locale.forLanguageTag("tr-TR"), "%.1f", totalArea);

                    StringBuilder infoText = new StringBuilder();
                    infoText.append("Sipariş No: ").append(order.optString("no", "-"));
                    infoText.append(" · ").append(countText).append(" Adet");
                    if (totalArea > 0) infoText.append(" · ").append(areaText).append(" M²");
                    infoText.append(" · ").append(money(totalPrice));

                    // Sipariş özeti, fiyat bekleyen uyarı bloğuyla aynı ölçü ve tasarım dilinde.
                    LinearLayout itemInfo = new LinearLayout(this);
                    itemInfo.setGravity(Gravity.CENTER_VERTICAL);
                    itemInfo.setPadding(dp(6), dp(5), dp(6), dp(5));
                    itemInfo.setBackground(roundRect(0xFFE4F0FF, dp(18), 0x00FFFFFF, 0));

                    TextView itemInfoIcon = new TextView(this);
                    itemInfoIcon.setText("№");
                    itemInfoIcon.setTextColor(Color.WHITE);
                    itemInfoIcon.setTextSize(14);
                    itemInfoIcon.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                    itemInfoIcon.setGravity(Gravity.CENTER);
                    itemInfoIcon.setBackground(roundRect(0xFF15549A, dp(40), 0x00FFFFFF, 0));
                    itemInfo.addView(itemInfoIcon, new LinearLayout.LayoutParams(dp(30), dp(30)));

                    TextView itemInfoText = new TextView(this);
                    itemInfoText.setText(infoText.toString());
                    itemInfoText.setSingleLine(true);
                    itemInfoText.setTextColor(0xFF092D70);
                    itemInfoText.setTextSize(12);
                    itemInfoText.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                    itemInfoText.setGravity(Gravity.CENTER_VERTICAL);
                    itemInfoText.setPadding(dp(8), 0, 0, 0);
                    itemInfo.addView(itemInfoText, new LinearLayout.LayoutParams(0, -2, 1));

                    LinearLayout.LayoutParams itemInfoLp = new LinearLayout.LayoutParams(-1, -2);
                    itemInfoLp.setMargins(0, dp(5), 0, dp(5));
                    body.addView(itemInfo, itemInfoLp);
                }

            }

            scroll.addView(body);

            card.addView(
                    scroll,
                    new LinearLayout.LayoutParams(
                            -1,
                            -2
                    )
            );

            LinearLayout actions = new LinearLayout(this);

            actions.setGravity(Gravity.CENTER);
            actions.setOrientation(LinearLayout.HORIZONTAL);

            if (order == null) {
                addAction(
                        actions,
                        "SİPARİŞ OLUŞTUR",
                        "create_order",
                        phone,
                        customerId,
                        orderId
                );
            } else {
                String primaryLabel = noPriceOrder
                        ? "ALINACAK"
                        : (statusLabel.isEmpty() ? "SİPARİŞİ GÖR" : statusLabel);
                addAction(
                        actions,
                        primaryLabel,
                        "view_order",
                        phone,
                        customerId,
                        orderId
                );
            }

            // Sipariş bulunan kartlarda müşteri bilgilerine doğrudan açılan aktif buton.
            if (order != null) {
                addAction(
                        actions,
                        "MÜŞTERİ",
                        "view_customer",
                        phone,
                        customerId,
                        orderId
                );
            }

            addAction(
                    actions,
                    "MESAJ",
                    "message",
                    phone,
                    customerId,
                    orderId
            );

            actions.setPadding(dp(6), dp(1), dp(6), dp(6));
            card.addView(actions);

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

            cardParams.gravity = Gravity.TOP | Gravity.LEFT;
            cardParams.x = dp(14);
            cardParams.y = centerY(callerView, cardParams.width);

            present(callerView, cardParams);

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Kart hatası", e);
            showCallerNotification(phone);
        }
    }

    // Kartın herhangi bir noktasından sürüklenmesini sağlar.
    // Hareket başlamazsa dokunma normal şekilde butonlara iletilir.
    private class DraggableCardLayout extends LinearLayout {
        private float downRawX;
        private float downRawY;
        private int startX;
        private int startY;
        private boolean dragging = false;
        private final int touchSlop = android.view.ViewConfiguration
                .get(CallScreeningService.this).getScaledTouchSlop();

        DraggableCardLayout() {
            super(CallScreeningService.this);
        }

        @Override
        public boolean dispatchTouchEvent(android.view.MotionEvent event) {
            int action = event.getActionMasked();

            if (action == android.view.MotionEvent.ACTION_DOWN) {
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                startX = cardParams != null ? cardParams.x : dp(14);
                startY = cardParams != null ? cardParams.y : dp(40);
                dragging = false;
                super.dispatchTouchEvent(event);
                return true;
            }

            if (action == android.view.MotionEvent.ACTION_MOVE) {
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                if (!dragging && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                    dragging = true;
                    // Sürükleme başlayınca alttaki buton basılmış sayılmasın.
                    android.view.MotionEvent cancel = android.view.MotionEvent.obtain(event);
                    cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                }
                if (dragging) {
                    moveCard(startX + Math.round(dx), startY + Math.round(dy));
                    return true;
                }
                return super.dispatchTouchEvent(event);
            }

            if (action == android.view.MotionEvent.ACTION_UP ||
                    action == android.view.MotionEvent.ACTION_CANCEL) {
                boolean wasDragging = dragging;
                dragging = false;
                if (wasDragging) {
                    // Sağa ya da sola yeterince kaydırılırsa kart kapanır.
                    if (action == android.view.MotionEvent.ACTION_UP
                            && Math.abs(event.getRawX() - downRawX) > getWidth() / 3f) {
                        removeCallerCard();
                    } else {
                        moveCard(startX, startY + Math.round(event.getRawY() - downRawY));
                    }
                    return true;
                }
            }
            return super.dispatchTouchEvent(event);
        }
    }

    private void moveCard(int x, int y) {
        if (cardParams == null) return;
        cardParams.x = x;
        cardParams.y = y;
        try {
            windowManager.updateViewLayout(callerView, cardParams);
        } catch (Exception ignored) {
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
                    // WhatsApp açılmadan önce arama kartını kapat.
                    openFromCard(i);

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

                // Uygulama açılmadan önce arama kartını kapat.
                openFromCard(i);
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
        t.setTextColor(0xFF102E68);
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
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(roundRect(0xFF15549A, dp(18), 0x00FFFFFF, 0));

        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, dp(42), 1);

        lp.setMargins(dp(4), 0, dp(4), 0);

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
                    // WhatsApp açılmadan önce arama kartını kapat.
                    openFromCard(i);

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

                // Uygulama açılmadan önce arama kartını kapat.
                openFromCard(i);
            }
        });
    }

    private void present(View view, WindowManager.LayoutParams lp) {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        boolean locked = km != null && km.isKeyguardLocked();
        CardWindowService overLock = CardWindowService.instance;

        if (locked && overLock != null && Build.VERSION.SDK_INT >= 22) {
            // Bu katman kilit ekranının üstünde durur; kartın dışındaki
            // dokunuşlar telefonun kendi tuşlarına gider.
            lp.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
            lp.y = dp(40); // alttaki cevaplama ve hoparlör tuşları açık kalsın
            windowManager = (WindowManager) overLock.getSystemService(WINDOW_SERVICE);
            windowManager.addView(view, lp);
            watchCall();
        } else {
            windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            windowManager.addView(view, lp);
        }
    }

    // Arama bitince kilit ekranındaki kartı kaldır.
    private void watchCall() {
        CALL_WATCH.removeCallbacksAndMessages(null);
        CALL_WATCH.postDelayed(new Runnable() {
            private boolean sawCall = false;

            @Override
            public void run() {
                if (callerView == null) return;

                boolean inCall;
                try {
                    android.telecom.TelecomManager tm =
                            (android.telecom.TelecomManager) getSystemService(TELECOM_SERVICE);
                    inCall = tm != null && tm.isInCall();
                } catch (SecurityException e) {
                    return;
                }

                if (inCall) {
                    sawCall = true;
                } else if (sawCall) {
                    removeCallerCard();
                    return;
                }
                CALL_WATCH.postDelayed(this, 1000);
            }
        }, 500);
    }

    private void openFromCard(Intent i) {
        removeCallerCard();
        startActivity(i);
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

        // Bildirim fallback'i de çağrı anında JSON taraması yapmasın.
        String title = "Gelen Arama";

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
