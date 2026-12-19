package com.aslanhali.app;

import android.telecom.Call;
import android.content.SharedPreferences;
import android.content.Context;
import android.net.Uri;
import android.content.Intent;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;

public class CallScreeningService extends android.telecom.CallScreeningService {

    private static final String CHANNEL_ID = "aslan_incoming_calls";

    @Override
    public void onScreenCall(Call.Details details) {
        String phone = "";

        try {
            Uri handle = details.getHandle();

            if (handle != null) {
                phone = handle.getSchemeSpecificPart();
            }

            saveCallHistory(phone);
            showCallerNotification(phone);

        } catch (Exception e) {
            android.util.Log.e(
                "AslanHali",
                "Incoming call handling error",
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
                "Call history save error",
                e
            );
        }
    }

    private void showCallerNotification(String phone) {

        createNotificationChannel();

        JSONObject customer = findCustomer(phone);

        boolean registered = customer != null;

        String title;
        String message;
        String action;

        String name = registered
            ? customer.optString("name", "Kayıtlı Müşteri")
            : "YENİ MÜŞTERİ";

        String address = registered
            ? customer.optString("addr", "")
            : "Kayıtlı değil.";

        String orderNo = registered
            ? customer.optString("orderNo", "")
            : "";

        String orderStatus = registered
            ? customer.optString("orderStatus", "")
            : "";

        String orderCount = registered
            ? customer.optString("orderCount", "0")
            : "0";

        String orderTotal = registered
            ? customer.optString("orderTotal", "0")
            : "0";

        String orderRest = registered
            ? customer.optString("orderRest", "0")
            : "0";

        if (!registered) {

            title = "ASLAN HALI YIKAMA · YENİ MÜŞTERİ";

            message =
                "Telefon: " + phone +
                "\nSipariş No: Yok" +
                "\nAdres: Kayıtlı değil." +
                "\nBu numara kayıtlı değil." +
                "\nKAYIT OLUŞTUR  ·  MESAJ";

            action = "Kayıt oluşturmak için bildirime dokunun.";

        } else if (orderNo.isEmpty()) {

            title = "ASLAN HALI YIKAMA · " + name;

            message =
                "Telefon: " + phone +
                "\nSipariş No: Açık sipariş yok" +
                "\nAdres: " + (address.isEmpty() ? "—" : address) +
                "\nVeresiye: " + orderRest + " TL" +
                "\nSİPARİŞ OLUŞTUR  ·  MESAJ";

            action = "Müşteri kaydı bulundu.";

        } else if ("yikamada".equals(orderStatus)) {

            title = "ASLAN HALI YIKAMA · " + name;

            message =
                "Telefon: " + phone +
                "\nSipariş No: " + orderNo +
                "\nAdres: " + address +
                "\nYıkama Bölümünde" +
                "\nHalı: " + orderCount +
                " adet · Toplam: " + orderTotal +
                " TL · Veresiye: " + orderRest +
                " TL\nSİPARİŞİ GÖR  ·  MESAJ";

            action = "Sipariş yıkama bölümünde.";

        } else {

            title = "ASLAN HALI YIKAMA · " + name;

            message =
                "Telefon: " + phone +
                "\nSipariş No: " + orderNo +
                "\nAdres: " + address +
                "\nSİPARİŞ AÇIK" +
                "\nFiyat / durum: " + orderStatus +
                "\nSİPARİŞİ GÖR  ·  MESAJ";

            action = "Açık sipariş bulundu.";
        }

        Intent launchIntent =
            getPackageManager().getLaunchIntentForPackage(
                getPackageName()
            );

        PendingIntent contentIntent = null;

        if (launchIntent != null) {

            launchIntent.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_CLEAR_TOP |
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            );

            launchIntent.putExtra("caller_number", phone);
            launchIntent.putExtra("caller_registered", registered);

            int pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT;

            if (Build.VERSION.SDK_INT >= 23) {
                pendingFlags |= PendingIntent.FLAG_IMMUTABLE;
            }

            contentIntent = PendingIntent.getActivity(
                this,
                phone.hashCode(),
                launchIntent,
                pendingFlags
            );
        }

        NotificationCompat.Builder builder =
            new NotificationCompat.Builder(this, CHANNEL_ID)

            .setSmallIcon(getApplicationInfo().icon)

            .setContentTitle(title)

            .setContentText(action)

            .setStyle(
                new NotificationCompat.BigTextStyle()
                    .setBigContentTitle(title)
                    .bigText(message)
            )

            .setPriority(NotificationCompat.PRIORITY_MAX)

            .setCategory(NotificationCompat.CATEGORY_CALL)

            .setAutoCancel(true)

            .setDefaults(Notification.DEFAULT_ALL);

        if (contentIntent != null) {
            builder.setContentIntent(contentIntent);
        }

        NotificationManager manager =
            (NotificationManager) getSystemService(
                Context.NOTIFICATION_SERVICE
            );

        if (manager != null) {
            manager.notify(7101, builder.build());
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

    private void createNotificationChannel() {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            NotificationChannel channel =
                new NotificationChannel(
                    CHANNEL_ID,
                    "Gelen Aramalar",
                    NotificationManager.IMPORTANCE_HIGH
                );

            channel.setDescription(
                "Aslan Halı müşteri arama bilgileri"
            );

            NotificationManager manager =
                getSystemService(NotificationManager.class);

            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }
}
