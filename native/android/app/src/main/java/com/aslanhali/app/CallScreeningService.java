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
    private static final String CHANNEL_ID = "aslan_incoming_calls_popup_v2";
    @Override public void onScreenCall(Call.Details details) {
        String phone = "";
        try {
            Uri handle = details.getHandle();
            if (handle != null) phone = handle.getSchemeSpecificPart();
            saveCallHistory(phone);
            showCallerPopup(phone);
        } catch (Exception e) {
            android.util.Log.e("AslanHali", "Incoming call handling error", e);
        }
        CallResponse response = new CallResponse.Builder().setDisallowCall(false)
            .setRejectCall(false).setSkipCallLog(false).setSkipNotification(false).build();
        respondToCall(details, response);
    }
    private void showCallerPopup(String phone) {
        createNotificationChannel();
        boolean registered = findCustomer(phone) != null;
        Intent popup = new Intent(this, IncomingCallActivity.class);
        popup.putExtra("caller_number", phone);
        popup.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent fullScreen = PendingIntent.getActivity(this, phone.hashCode(), popup, flags);
        String title = registered ? findCustomer(phone).optString("name", "Kayıtlı Müşteri") : "YENİ MÜŞTERİ";
        Notification n = new NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(getApplicationInfo().icon).setContentTitle(title)
            .setContentText((registered ? "Kayıtlı müşteri arıyor: " : "Bu numara kayıtlı değil: ") + phone)
            .setCategory(NotificationCompat.CATEGORY_CALL).setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setOngoing(true)
            .setDefaults(Notification.DEFAULT_ALL).setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen).build();
        NotificationManager nm = (NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(7102, n);
    }
    private JSONObject findCustomer(String phone) {
        try {
            JSONArray a = new JSONArray(getSharedPreferences("AslanCallerId", MODE_PRIVATE).getString("customers", "[]"));
            String key = phoneKey(phone);
            for (int i=0;i<a.length();i++) {
                JSONObject c=a.optJSONObject(i);
                if(c!=null && key.equals(phoneKey(c.optString("phone","")))) return c;
            }
        } catch(Exception e) { android.util.Log.e("AslanHali","Customer lookup error",e); }
        return null;
    }
    private String phoneKey(String s) {
        if(s==null)return "";
        String d=s.replaceAll("[^0-9]","");
        return d.length()>10?d.substring(d.length()-10):d;
    }
    private void saveCallHistory(String phone) {
        try {
            SharedPreferences p=getSharedPreferences("AslanCallHistory",Context.MODE_PRIVATE);
            JSONArray a=new JSONArray(p.getString("calls","[]"));
            JSONObject c=new JSONObject(); c.put("phone",phone); c.put("direction","incoming"); c.put("time",System.currentTimeMillis()); a.put(c);
            JSONArray recent=new JSONArray(); int start=Math.max(0,a.length()-200);
            for(int i=start;i<a.length();i++)recent.put(a.get(i));
            p.edit().putString("calls",recent.toString()).apply();
        } catch(Exception e) { android.util.Log.e("AslanHali","Call history save error",e); }
    }
    private void createNotificationChannel() {
        if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O) {
            NotificationChannel ch=new NotificationChannel(CHANNEL_ID,"Gelen Arama Açılır Kartı",NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Aslan Halı gelen arama müşteri kartı"); ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager nm=getSystemService(NotificationManager.class);
            if(nm!=null)nm.createNotificationChannel(ch);
        }
    }
}