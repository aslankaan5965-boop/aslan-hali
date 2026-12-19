package com.aslanhali.app;

import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.content.SharedPreferences;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.json.JSONArray;
import org.json.JSONObject;

public class CallScreeningService extends CallScreeningService {

    private static final String CHANNEL_ID = "aslan_incoming_calls_v2";
    private static final int NOTIFICATION_ID = 7101;

    @Override
    public void onScreenCall(Call.Details details) {

        String phone = "";

        try {
            Uri handle = details.getHandle();

            if (handle != null) {
                phone = handle.getSchemeSpecificPart();
            }

            if (phone != null && !phone.trim().isEmpty()) {
                saveCallHistory(phone);
                showCallerNotification(phone);
            }

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Arama hatası", e);
        }

        CallResponse response = new CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build();

        respondToCall(details, response);
    }

    private void showCallerNotification(String phone) {

        createNotificationChannel();

        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            android.util.Log.e("AslanHali", "Bildirim izni kapalı");
            return;
        }

        JSONObject customer = findCustomer(phone);

        boolean registered = customer != null;

        String name = registered
            ? customer.optString("name", "Kayıtlı Müşteri")
            : "YENİ MÜŞTERİ";

        String address = registered
            ? customer.optString("addr", "Adres kayıtlı değil")
            : "Kayıtlı değil.";

        String orderNo = registered
            ? customer.optString("orderNo", "")
            : "";

        String orderStatus = registered
            ? customer.optString("orderStatus", "")
            : "";

        String orderRest = registered
            ? customer.optString("orderRest", "0")
            : "0";

        String title;
        String message;

        if (!registered) {

            title = "ASLAN HALI YIKAMA";
            message =
                "📞 " + phone +
                "\n\nYENİ MÜŞTERİ" +
                "\nSipariş No: Yok" +
                "\nAdres: Kayıtlı değil." +
                "\n\nBu numara kayıtlı değil.";

        } else if (orderNo.isEmpty()) {

            title = "ASLAN HALI YIKAMA";
            message =
                "📞 " + phone +
                "\n\n" + name +
                "\nSipariş No: Açık sipariş yok" +
                "\nAdres: " + address +
                "\nVeresiye: " + orderRest + " TL";

        } else if ("yikamada".equals(orderStatus)) {

            title = "ASLAN HALI YIKAMA";
            message =
                "📞 " + phone +
                "\n\n" + name +
                "\nSipariş No: " + orderNo +
                "\nAdres: " + address +
                "\n\n✓ Yıkama bölümünde";

        } else {

            title = "ASLAN HALI YIKAMA";
            message =
                "📞 " + phone +
                "\n\n" + name +
                "\nSipariş No: " + orderNo +
                "\nAdres: " + address +
                "\nSipariş durumu: " + orderStatus;
        }

        Intent launchIntent =
            getPackageManager().getLaunchIntentForPackage(getPackageName());

        PendingIntent contentIntent = null;

        if (launchIntent != null) {

            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_CLEAR_TOP |
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            );

            launchIntent.putExtra("caller_number", phone);
            launchIntent.putExtra("caller_registered", registered);

            int flags = PendingIntent.FLAG_UPDATE_CURRENT;

            if (Build.VERSION.SDK_INT >= 23) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }

            contentIntent = PendingIntent.getActivity(
                this,
                NOTIFICATION_ID,
                launchIntent,
                flags
            );
        }

        NotificationCompat.Builder builder =
            new NotificationCompat.Builder(this, CHANNEL_ID)

            .setSmallIcon(getApplicationInfo().icon)

            .setContentTitle(title)
            .setContentText(name)

            .setStyle(
                new NotificationCompat.BigTextStyle()
                    .setBigContentTitle(title)
                    .bigText(message)
            )

            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)

            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

            .setAutoCancel(true)
            .setOnlyAlertOnce(false)

            .setDefaults(Notification.DEFAULT_ALL)

            .setTimeoutAfter(15000);

        if (contentIntent != null) {
            builder.setContentIntent(contentIntent);
        }

        NotificationManager manager =
            (NotificationManager) getSystemService(
                Context.NOTIFICATION_SERVICE
            );

        if (manager != null) {
            manager.notify(NOTIFICATION_ID, builder.build());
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

            for (int i = 0; i < customers.length(); i++) {

                JSONObject customer = customers.optJSONObject(i);

                if (customer == null) continue;

                String savedKey = phoneKey(
                    customer.optString("phone", "")
                );

                if (!savedKey.isEmpty() &&
                    savedKey.equals(incomingKey)) {
                    return customer;
                }
            }

        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Müşteri arama hatası", e);
        }

        return null;
    }

    private String phoneKey(String value) {

        if (value == null) return "";

        String digits = value.replaceAll("[^0-9]", "");

        if (digits.length() > 10) {
            digits = digits.substring(digits.length() - 10);
        }

        return digits;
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
            android.util.Log.e("AslanHali", "Arama geçmişi hatası", e);
        }
    }

    private void createNotificationChannel() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            NotificationChannel channel =
                new NotificationChannel(
                    CHANNEL_ID,
                    "Aslan Halı Gelen Aramalar",
                    NotificationManager.IMPORTANCE_HIGH
                );

            channel.setDescription(
                "Gelen aramalarda müşteri bilgilerini ekranda gösterir."
            );

            channel.enableVibration(true);
            channel.setLockscreenVisibility(
                Notification.VISIBILITY_PUBLIC
            );

            NotificationManager manager =
                getSystemService(NotificationManager.class);

            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }
}
